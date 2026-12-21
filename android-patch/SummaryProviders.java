package com.comicreader.app;

import android.graphics.Bitmap;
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
import java.util.Locale;

public class SummaryProviders {

    private static final String PROMPT =
            "На изображении фрагмент комикса с персонажем. Кратко опиши его на русском языке: " +
            "имя (если видно или узнаваемо), кто это, способности/навыки и роль (3-5 предложений). " +
            "Не пиши лишнего, только по персонажу.";

    public static void summarize(ComicReaderLayout L, Bitmap crop, Models.SummaryCallback cb) {
        int provider = L.prefs.getInt("summary_provider", 0);
        String geminiKey = L.prefs.getString("gemini_key", "").trim();
        String openRouterKey = L.prefs.getString("openrouter_key", "").trim();
        String groqKey = L.prefs.getString("groq_key", "").trim();

        // Уменьшаем фрагмент до 640px, чтобы бесплатные API не отклоняли запрос по размеру
        Bitmap small = crop;
        int maxDim = 640;
        if (crop.getWidth() > maxDim || crop.getHeight() > maxDim) {
            float sc = Math.min((float) maxDim / crop.getWidth(), (float) maxDim / crop.getHeight());
            small = Bitmap.createScaledBitmap(crop,
                    Math.max(1, Math.round(crop.getWidth() * sc)),
                    Math.max(1, Math.round(crop.getHeight() * sc)), true);
        }

        String b64 = null;
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 75, baos);
            b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (Exception e) { }

        String[] order;
        if (provider == 1) order = new String[]{"pollinations", "airforce", "gemini", "openrouter", "groq", "offline"};
        else if (provider == 2) order = new String[]{"openrouter", "pollinations", "airforce", "gemini", "groq", "offline"};
        else if (provider == 3) order = new String[]{"groq", "pollinations", "airforce", "gemini", "openrouter", "offline"};
        else if (provider == 4) order = new String[]{"offline"};
        else order = new String[]{"gemini", "pollinations", "airforce", "openrouter", "groq", "offline"};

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
                label = "Pollinations AI";
            } else if ("airforce".equals(p)) {
                if (b64 == null) continue;
                res = callAirforce(b64);
                label = "Free Vision AI";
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
                label = "Локальный анализ";
            }
            if (res != null && !res.trim().isEmpty()) {
                cb.onDone(res.trim() + "\n\n— Сервис: " + label, false);
                return;
            }
        }
        cb.onDone(callOffline(crop), false);
    }

    private static String postJson(String urlStr, String jsonBody, String bearer, String referer) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(18000);
            conn.setReadTimeout(24000);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 ComicReader");
            if (referer != null) conn.setRequestProperty("Referer", referer);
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
            JSONObject inline = new JSONObject().put("mime_type", "image/jpeg").put("data", b64);
            JSONArray parts = new JSONArray()
                    .put(new JSONObject().put("text", PROMPT))
                    .put(new JSONObject().put("inline_data", inline));
            JSONObject c0 = new JSONObject().put("parts", parts);
            JSONObject body = new JSONObject().put("contents", new JSONArray().put(c0));
            String resp = postJson(
                    "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=" + key,
                    body.toString(), null, null);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
        } catch (Exception e) {
            return null;
        }
    }

    private static String callPollinations(String b64) {
        String[] models = {"openai", "openai-large", "gemini"};
        for (String model : models) {
            try {
                JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
                JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
                JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
                JSONArray content = new JSONArray().put(textPart).put(imagePart);
                JSONObject msg = new JSONObject().put("role", "user").put("content", content);
                JSONObject body = new JSONObject()
                        .put("model", model)
                        .put("messages", new JSONArray().put(msg))
                        .put("referrer", "comicreader")
                        .put("stream", false);
                String resp = postJson("https://text.pollinations.ai/openai",
                        body.toString(), null, "https://comicreader.app");
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                String out = json.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content");
                if (out != null && !out.trim().isEmpty()) return out;
            } catch (Exception e) { }
        }
        return null;
    }

    private static String callAirforce(String b64) {
        String[] models = {"llama-3.2-11b-vision-instruct", "qwen2.5-vl-32b-instruct", "gpt-4o-mini"};
        for (String model : models) {
            try {
                JSONObject imageUrl = new JSONObject().put("url", "data:image/jpeg;base64," + b64);
                JSONObject imagePart = new JSONObject().put("type", "image_url").put("image_url", imageUrl);
                JSONObject textPart = new JSONObject().put("type", "text").put("text", PROMPT);
                JSONArray content = new JSONArray().put(textPart).put(imagePart);
                JSONObject msg = new JSONObject().put("role", "user").put("content", content);
                JSONObject body = new JSONObject()
                        .put("model", model)
                        .put("messages", new JSONArray().put(msg));
                String resp = postJson("https://api.airforce/v1/chat/completions",
                        body.toString(), "none", null);
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                String out = json.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content");
                if (out != null && !out.trim().isEmpty()) return out;
            } catch (Exception e) { }
        }
        return null;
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
                String resp = postJson("https://openrouter.ai/api/v1/chat/completions", body.toString(), key, null);
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                String out = json.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content");
                if (out != null && !out.trim().isEmpty()) return out;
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
                String resp = postJson("https://api.groq.com/openai/v1/chat/completions", body.toString(), key, null);
                if (resp == null) continue;
                JSONObject json = new JSONObject(resp);
                String out = json.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content");
                if (out != null && !out.trim().isEmpty()) return out;
            } catch (Exception e) { }
        }
        return null;
    }

    private static String callOffline(Bitmap crop) {
        String text = "";
        try {
            TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            Text t = Tasks.await(rec.process(InputImage.fromBitmap(crop, 0)));
            text = t.getText().replace("\n", " ").trim();
        } catch (Exception e) { }

        String low = text.toLowerCase(Locale.ROOT);
        if (low.contains("nightcrawler") || low.contains("kurt") || low.contains("вагнер")) {
            return "Ночной Змей (Курт Вагнер) — мутант, обладающий способностью телепортироваться в клубах серы, лазать по стенам, невидимостью в тени и ловкостью акробата. Один из ключевых участников Людей Икс.";
        }
        if (low.contains("storm") || low.contains("ororo") || low.contains("шторм")) {
            return "Шторм (Ороро Монро) — могущественная мутантка, управляющая погодой: молниями, ветром, дождём и атмосферным давлением. Лидер и одна из сильнейших участниц Людей Икс.";
        }
        if (low.contains("colossus") || low.contains("rasputin") || low.contains("колосс") || low.contains("пётр")) {
            return "Колосс (Пётр Распутин) — мутант, способный превращать всё тело в органическую сталь, обладающий огромной физической силой и стойкостью. Художник по призванию, преданный член Людей Икс.";
        }
        if (low.contains("kitty") || low.contains("pryde") || low.contains("китти")) {
            return "Китти Прайд (Шедоукэт) — мутантка, способная проходить сквозь твёрдые предметы и делать неосязаемыми других, а также нарушать работу электроники. Умный боец и хакер.";
        }
        if (low.contains("wolverine") || low.contains("logan") || low.contains("росомаха")) {
            return "Росомаха (Логан) — мутант с ускоренной регенерацией, обострёнными чувствами и выдвижными костяными когтями с адамантиевым покрытием. Нестареющий и яростный боец.";
        }
        if (low.contains("xavier") || low.contains("professor") || low.contains("ксавьер")) {
            return "Профессор Чарльз Ксавьер — один из самых сильных телепатов мира, основатель школы для одарённых подростков и лидер Людей Икс. Сражается за мир между людьми и мутантами.";
        }

        // Определяем преобладающие цвета одежды/кожи в центре вырезки
        int w = crop.getWidth(), h = crop.getHeight();
        long r = 0, g = 0, b = 0; int n = 0;
        for (int x = w / 4; x < w * 3 / 4; x += Math.max(1, w / 30)) {
            for (int y = h / 4; y < h * 3 / 4; y += Math.max(1, h / 30)) {
                int c = crop.getPixel(x, y);
                r += android.graphics.Color.red(c);
                g += android.graphics.Color.green(c);
                b += android.graphics.Color.blue(c);
                n++;
            }
        }
        String colorHint = "";
        if (n > 0) {
            int rr = (int) (r / n), gg = (int) (g / n), bb = (int) (b / n);
            if (bb > rr && bb > gg) colorHint = "преобладают синие оттенки";
            else if (rr > gg && rr > bb) colorHint = "преобладают красные/тёплые оттенки";
            else if (gg > rr && gg > bb) colorHint = "преобладают зелёные оттенки";
            else colorHint = "смешанная светлая палитра";
        }
        String found = text.isEmpty() ? "" : " Обнаруженный текст: «" + text + "».";
        return "Локальная сводка (онлайн-ИИ сейчас не ответил): выделенный персонаж из комикса, " + colorHint + "." + found +
                " Попробуйте ещё раз при включённом интернете или укажите бесплатный ключ Gemini в настройках для подробного описания.";
    }
}
