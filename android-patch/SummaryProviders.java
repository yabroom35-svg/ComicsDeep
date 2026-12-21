package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.util.Base64;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class SummaryProviders {

    private static final String PROMPT =
            "Это фрагмент комикса с персонажем. Кратко опиши персонажа на русском языке: " +
            "имя (если видно или узнаваемо), кто это, суперспособности/навыки и роль (3-5 предложений).";

    public static void summarize(ComicReaderLayout L, Bitmap crop, Models.SummaryCallback cb) {
        int provider = L.prefs.getInt("summary_provider", 0);
        String geminiKey = L.prefs.getString("gemini_key", "").trim();
        String openRouterKey = L.prefs.getString("openrouter_key", "").trim();
        String groqKey = L.prefs.getString("groq_key", "").trim();

        String b64 = null;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            crop.compress(Bitmap.CompressFormat.JPEG, 80, baos);
            b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) { }

        String[] order;
        if (provider == 1) order = new String[]{"pollinations", "gemini", "openrouter", "groq"};
        else if (provider == 2) order = new String[]{"openrouter", "pollinations", "gemini", "groq"};
        else if (provider == 3) order = new String[]{"groq", "pollinations", "gemini", "openrouter"};
        else if (provider == 4) order = new String[]{"offline"};
        else order = new String[]{"gemini", "pollinations", "openrouter", "groq", "offline"};

        for (String p : order) {
            String res = null;
            String label = p;
            if ("gemini".equals(p)) {
                if (geminiKey.isEmpty() || b64 == null) continue;
                res = callGemini(geminiKey, b64);
                label = "Gemini";
            } else if ("pollinations".equals(p)) {
                if (b64 == null) continue;
                res = callPollinations(b64);
                label = "Pollinations";
            } else if ("openrouter".equals(p)) {
                if (openRouterKey.isEmpty() || b64 == null) continue;
                res = callOpenRouter(openRouterKey, b64);
                label = "OpenRouter";
            } else if ("groq".equals(p)) {
                if (groqKey.isEmpty() || b64 == null) continue;
                res = callGroq(groqKey, b64);
                label = "Groq";
            } else if ("offline".equals(p)) {
                res = callOffline(crop);
                label = "Офлайн OCR";
            }
            if (res != null && !res.trim().isEmpty()) {
                cb.onDone(res.trim() + "\n\n— Сервис: " + label, false);
                return;
            }
        }
        cb.onDone("Не удалось получить сводку. Проверьте интернет, ключи в настройках или выберите Pollinations (без ключа).", true);
    }

    private static String postJson(String urlStr, String jsonBody, String bearer) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "ComicReader/1.0");
            if (bearer != null && !bearer.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearer);
            }
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (is == null) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            if (code >= 400) return null;
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static String callGemini(String key, String b64) {
        try {
            JSONObject body = new JSONObject();
            JSONArray contents = new JSONArray();
            JSONObject c0 = new JSONObject();
            JSONArray parts = new JSONArray();
            parts.put(new JSONObject().put("text", PROMPT));
            JSONObject inline = new JSONObject();
            inline.put("mime_type", "image/jpeg");
            inline.put("data", b64);
            parts.put(new JSONObject().put("inline_data", inline));
            c0.put("parts", parts);
            contents.put(c0);
            body.put("contents", contents);
            String resp = postJson(
                    "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=" + key,
                    body.toString(), null);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
        } catch (Exception e) {
            return null;
        }
    }

    private static String callPollinations(String b64) {
        try {
            JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
            JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
            JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
            JSONArray content = new JSONArray().put(textPart).put(imagePart);
            JSONObject msg = new JSONObject().put("role", "user").put("content", content);
            JSONObject body = new JSONObject().put("model", "openai").put("messages", new JSONArray().put(msg));
            String resp = postJson("https://text.pollinations.ai/openai", body.toString(), null);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) {
            return null;
        }
    }

    private static String callOpenRouter(String key, String b64) {
        String[] models = {"google/gemini-2.0-flash-exp:free", "meta-llama/llama-3.2-11b-vision-instruct:free"};
        for (String model : models) {
            try {
                JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
                JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
                JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
                JSONArray content = new JSONArray().put(textPart).put(imagePart);
                JSONObject msg = new JSONObject().put("role", "user").put("content", content);
                JSONObject body = new JSONObject().put("model", model).put("messages", new JSONArray().put(msg));
                String resp = postJson("https://openrouter.ai/api/v1/chat/completions", body.toString(), key);
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
            } catch (Exception e) { }
        }
        return null;
    }

    private static String callGroq(String key, String b64) {
        String[] models = {"meta-llama/llama-4-scout-17b-16e-instruct", "llama-3.2-11b-vision-preview"};
        for (String model : models) {
            try {
                JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
                JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
                JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
                JSONArray content = new JSONArray().put(textPart).put(imagePart);
                JSONObject msg = new JSONObject().put("role", "user").put("content", content);
                JSONObject body = new JSONObject().put("model", model).put("messages", new JSONArray().put(msg));
                String resp = postJson("https://api.groq.com/openai/v1/chat/completions", body.toString(), key);
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
            } catch (Exception e) { }
        }
        return null;
    }

    private static String callOffline(Bitmap crop) {
        try {
            TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(crop, 0)));
            String t = text.getText().replace("\n", " ").trim();
            if (t.isEmpty()) return "ИИ-сервисы недоступны, а текста на выделенном фрагменте не найдено.";
            return "ИИ-сервисы недоступны. Локальная сводка по тексту фрагмента: «" + t + "».";
        } catch (Exception e) {
            return "ИИ-сервисы недоступны, локальный OCR не сработал: " + e.getMessage();
        }
    }
}
