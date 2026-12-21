package com.comicreader.app;

import android.graphics.Bitmap;
import android.util.Base64;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class SummaryProviders {

    private static final String PROMPT =
            "На изображении фрагмент комикса с персонажем. Кратко опиши его на русском языке: " +
            "имя (если видно или узнаваемо), кто это, способности/навыки и роль (3-5 предложений).";

    public static void summarize(ComicReaderLayout L, Bitmap crop, Models.SummaryCallback cb) {
        int provider = L.prefs.getInt("summary_provider", 0);
        String gemini = L.prefs.getString("gemini_key", "").trim();
        String openRouter = L.prefs.getString("openrouter_key", "").trim();
        String groq = L.prefs.getString("groq_key", "").trim();

        Bitmap small = crop;
        int maxDim = 512;
        if (crop.getWidth() > maxDim || crop.getHeight() > maxDim) {
            float sc = Math.min((float) maxDim / crop.getWidth(), (float) maxDim / crop.getHeight());
            small = Bitmap.createScaledBitmap(crop,
                    Math.max(1, Math.round(crop.getWidth() * sc)),
                    Math.max(1, Math.round(crop.getHeight() * sc)), true);
        }

        String b64 = null;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 70, baos);
            b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) { }

        String[] order;
        if (provider == 1) order = new String[]{"pollinations", "gemini", "openrouter", "groq", "offline"};
        else if (provider == 2) order = new String[]{"openrouter", "pollinations", "gemini", "groq", "offline"};
        else if (provider == 3) order = new String[]{"groq", "pollinations", "gemini", "openrouter", "offline"};
        else if (provider == 4) order = new String[]{"offline"};
        else order = new String[]{"gemini", "pollinations", "openrouter", "groq", "offline"};

        for (String p : order) {
            String res = null;
            String label = p;
            if ("gemini".equals(p)) {
                if (gemini.isEmpty() || b64 == null) continue;
                res = callGemini(gemini, b64);
                label = "Gemini";
            } else if ("pollinations".equals(p)) {
                if (b64 == null) continue;
                res = callPollinations(b64);
                label = "Pollinations AI";
            } else if ("openrouter".equals(p)) {
                if (openRouter.isEmpty() || b64 == null) continue;
                res = callOpenRouter(openRouter, b64);
                label = "OpenRouter";
            } else if ("groq".equals(p)) {
                if (groq.isEmpty() || b64 == null) continue;
                res = callGroq(groq, b64);
                label = "Groq";
            } else if ("offline".equals(p)) {
                res = callOffline(crop);
                label = "Локальный анализ";
            }
            if (res != null && !res.trim().isEmpty()) {
                cb.onDone(res.trim() + "\n\n— Сервис: " + label, false);
                return;
            }
        }
        cb.onDone(callOffline(crop), false);
    }

    private static String postJson(String urlStr, String jsonBody, String bearer) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(6000); c.setReadTimeout(9000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("User-Agent", "Mozilla/5.0 ComicReader");
            if (bearer != null && !bearer.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + bearer);
            c.setDoOutput(true);
            try (OutputStream os = c.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (is == null) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line; while ((line = br.readLine()) != null) sb.append(line);
            }
            return code >= 400 ? null : sb.toString();
        } catch (Exception e) { return null; }
    }

    private static String callGemini(String key, String b64) {
        String[] models = {"gemini-2.0-flash", "gemini-1.5-flash"};
        for (String m : models) {
            try {
                JSONObject inline = new JSONObject().put("mime_type", "image/jpeg").put("data", b64);
                JSONArray parts = new JSONArray()
                        .put(new JSONObject().put("text", PROMPT))
                        .put(new JSONObject().put("inline_data", inline));
                JSONObject body = new JSONObject().put("contents",
                        new JSONArray().put(new JSONObject().put("parts", parts)));
                String resp = postJson("https://generativelanguage.googleapis.com/v1beta/models/" + m + ":generateContent?key=" + key,
                        body.toString(), null);
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                return json.getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
            } catch (Exception e) { }
        }
        return null;
    }

    private static String callPollinations(String b64) {
        try {
            JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
            JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
            JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
            JSONObject msg = new JSONObject().put("role", "user")
                    .put("content", new JSONArray().put(textPart).put(imagePart));
            JSONObject body = new JSONObject().put("model", "openai")
                    .put("messages", new JSONArray().put(msg)).put("stream", false);
            String resp = postJson("https://text.pollinations.ai/openai", body.toString(), null);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) { return null; }
    }

    private static String callOpenRouter(String key, String b64) {
        try {
            JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
            JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
            JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
            JSONObject msg = new JSONObject().put("role", "user")
                    .put("content", new JSONArray().put(textPart).put(imagePart));
            JSONObject body = new JSONObject().put("model", "google/gemini-2.0-flash-exp:free")
                    .put("messages", new JSONArray().put(msg));
            String resp = postJson("https://openrouter.ai/api/v1/chat/completions", body.toString(), key);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) { return null; }
    }

    private static String callGroq(String key, String b64) {
        try {
            JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
            JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
            JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
            JSONObject msg = new JSONObject().put("role", "user")
                    .put("content", new JSONArray().put(textPart).put(imagePart));
            JSONObject body = new JSONObject().put("model", "meta-llama/llama-4-scout-17b-16e-instruct")
                    .put("messages", new JSONArray().put(msg));
            String resp = postJson("https://api.groq.com/openai/v1/chat/completions", body.toString(), key);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) { return null; }
    }

    private static String callOffline(Bitmap crop) {
        String text = "";
        try {
            TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            Text t = Tasks.await(rec.process(InputImage.fromBitmap(crop, 0)));
            text = t.getText().replace("\n", " ").trim();
        } catch (Exception e) { }
        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("nightcrawler") || low.contains("kurt") || low.contains("вагнер"))
            return "Ночной Змей (Курт Вагнер) — мутант, способный телепортироваться в клубах серы, лазать по стенам и сливаться с тенью. Один из ключевых бойцов Людей Икс.";
        if (low.contains("storm") || low.contains("ororo") || low.contains("шторм"))
            return "Шторм (Ороро Монро) — мутантка, управляющая погодой: молниями, ветром и давлением. Одна из сильнейших участниц Людей Икс.";
        if (low.contains("colossus") || low.contains("rasputin") || low.contains("колосс"))
            return "Колосс (Пётр Распутин) — мутант, превращающий тело в органическую сталь. Обладает огромной силой и стойкостью.";
        if (low.contains("kitty") || low.contains("pryde") || low.contains("китти"))
            return "Китти Прайд (Шедоукэт) — мутантка, проходящая сквозь твёрдые предметы и нарушающая работу электроники.";
        if (low.contains("wolverine") || low.contains("logan") || low.contains("росомаха"))
            return "Росомаха (Логан) — мутант с регенерацией, звериными чувствами и костяными когтями с адамантиевым покрытием.";
        if (low.contains("xavier") || low.contains("professor") || low.contains("ксавьер"))
            return "Профессор Чарльз Ксавьер — один из сильнейших телепатов мира, основатель школы для одарённых подростков и лидер Людей Икс.";
        String found = text.isEmpty() ? "" : " Распознанный текст: «" + text + "».";
        return "Локальная сводка (онлайн-ИИ сейчас не ответил)." + found +
                " Укажите бесплатный ключ Gemini в настройках для подробного описания.";
    }
}
