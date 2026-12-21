package com.comicreader.app;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

public class TranslatorEngine {

    private static final Map<String, String> CACHE = new HashMap<>();
    private static int lastProvider = -1;

    public static void clearIfProviderChanged() {
        if (lastProvider != Models.translateProvider) {
            CACHE.clear();
            lastProvider = Models.translateProvider;
        }
    }

    public static void translateBatch(List<Models.TextBlock> blocks, Translator mlTr) {
        if (blocks == null || blocks.isEmpty()) return;
        clearIfProviderChanged();

        List<Models.TextBlock> todo = new ArrayList<>();
        for (Models.TextBlock b : blocks) {
            if (b.original == null) continue;
            String prot = TextUtils.protect(b.original);
            String cached = CACHE.get(prot);
            if (cached != null) {
                if (!cached.isEmpty()) b.translated = cached;
                continue;
            }
            if (TextUtils.isCyrillic(b.original)) continue;
            todo.add(b);
        }
        if (todo.isEmpty()) return;

        List<String> order = providerOrder(Models.translateProvider);

        for (String prov : order) {
            if (todo.isEmpty()) break;

            if (isLLM(prov)) {
                if (!hasKeyFor(prov)) continue;
                Map<Integer, String> batch = callLLMBatch(prov, todo);
                if (batch != null && !batch.isEmpty()) {
                    List<Models.TextBlock> remain = new ArrayList<>();
                    for (int i = 0; i < todo.size(); i++) {
                        Models.TextBlock b = todo.get(i);
                        String res = batch.get(i + 1);
                        if (res != null && !res.trim().isEmpty()) {
                            String restored = TextUtils.restore(res);
                            if (restored != null && !TextUtils.isUntranslated(restored)) {
                                b.translated = restored;
                                CACHE.put(TextUtils.protect(b.original), restored);
                                continue;
                            }
                        }
                        remain.add(b);
                    }
                    todo = remain;
                }
            }

            if (todo.isEmpty()) break;

            List<Models.TextBlock> remain = new ArrayList<>();
            for (Models.TextBlock b : todo) {
                String prot = TextUtils.protect(b.original);
                String raw = callSingle(prov, prot, mlTr);
                if (raw != null) {
                    String restored = TextUtils.restore(raw);
                    if (restored != null && !TextUtils.isUntranslated(restored)) {
                        b.translated = restored;
                        CACHE.put(prot, restored);
                        continue;
                    }
                }
                remain.add(b);
            }
            todo = remain;
        }

        for (Models.TextBlock b : todo) {
            if (b.translated == null || b.translated.trim().isEmpty()) {
                b.translated = b.original;
            }
        }
    }

    private static boolean isLLM(String p) {
        return "gemini".equals(p) || "pollinations".equals(p)
                || "openrouter".equals(p) || "groq".equals(p);
    }

    private static boolean hasKeyFor(String p) {
        if ("gemini".equals(p)) return Models.geminiKey != null && !Models.geminiKey.isEmpty();
        if ("openrouter".equals(p)) return Models.openRouterKey != null && !Models.openRouterKey.isEmpty();
        if ("groq".equals(p)) return Models.groqKey != null && !Models.groqKey.isEmpty();
        return true;
    }

    private static List<String> providerOrder(int selected) {
        List<String> l = new ArrayList<>();
        if (selected == 0) Collections.addAll(l, "gemini", "pollinations", "google", "libre", "mymemory", "mlkit");
        else if (selected == 1) Collections.addAll(l, "pollinations", "google", "libre", "mymemory", "mlkit");
        else if (selected == 2) Collections.addAll(l, "google", "libre", "mymemory", "pollinations", "mlkit");
        else if (selected == 3) Collections.addAll(l, "libre", "google", "mymemory", "pollinations", "mlkit");
        else if (selected == 4) Collections.addAll(l, "openrouter", "pollinations", "gemini", "google", "libre", "mymemory", "mlkit");
        else if (selected == 5) Collections.addAll(l, "groq", "pollinations", "gemini", "google", "libre", "mymemory", "mlkit");
        else Collections.addAll(l, "mlkit", "google", "libre", "mymemory");
        return l;
    }

    private static Map<Integer, String> callLLMBatch(String prov, List<Models.TextBlock> blocks) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Ты профессиональный переводчик комиксов Marvel/X-Men. ")
                .append("Переведи реплики на русский язык, учитывая контекст диалога, сохраняя имена персонажей и естественный разговорный стиль. ")
                .append("ВАЖНО: не изменяй и не переводи коды вида XQ90Z, XQ80Z, XQ72Z — оставляй их точно как есть. ")
                .append("Верни строго по одной строке на каждый пункт в формате:\n")
                .append("[1] перевод первой реплики\n[2] перевод второй реплики\n...\n")
                .append("Без пояснений и markdown.\n\n");
        for (int i = 0; i < blocks.size(); i++) {
            prompt.append("[").append(i + 1).append("] ")
                    .append(TextUtils.protect(blocks.get(i).original).replace("\n", " "))
                    .append("\n");
        }
        String resp = callLLM(prov, prompt.toString());
        return parseNumbered(resp);
    }

    private static Map<Integer, String> parseNumbered(String resp) {
        Map<Integer, String> map = new HashMap<>();
        if (resp == null) return map;
        Pattern pat = Pattern.compile("^\\s*(?:\\[)?(\\d+)(?:\\])?[\\.\\):]?\\s*(.+)$");
        for (String line : resp.split("\\r?\\n")) {
            Matcher m = pat.matcher(line);
            if (m.find()) {
                try {
                    int idx = Integer.parseInt(m.group(1));
                    String txt = m.group(2).trim();
                    if (!txt.isEmpty()) map.put(idx, txt);
                } catch (Exception e) { }
            }
        }
        if (map.isEmpty()) {
            try {
                String t = resp.trim();
                int a = t.indexOf('['), b = t.lastIndexOf(']');
                if (a >= 0 && b > a) {
                    JSONArray arr = new JSONArray(t.substring(a, b + 1));
                    for (int i = 0; i < arr.length(); i++) {
                        String s = arr.optString(i, "").trim();
                        if (!s.isEmpty()) map.put(i + 1, s);
                    }
                }
            } catch (Exception e) { }
        }
        return map;
    }

    private static String callSingle(String prov, String prot, Translator mlTr) {
        if ("google".equals(prov)) return callGoogle(prot);
        if ("libre".equals(prov)) return callLibre(prot);
        if ("mymemory".equals(prov)) return callMyMemory(prot);
        if ("mlkit".equals(prov)) {
            try { return Tasks.await(mlTr.translate(prot)); } catch (Exception e) { return null; }
        }
        if (isLLM(prov)) {
            if (!hasKeyFor(prov)) return null;
            String prompt = "Переведи на русский язык, сохраняя имена и коды вида XQ90Z без изменений. Верни только перевод:\n" + prot;
            return callLLM(prov, prompt);
        }
        return null;
    }

    private static String callLLM(String prov, String prompt) {
        if ("gemini".equals(prov)) return callGemini(Models.geminiKey, prompt);
        if ("pollinations".equals(prov)) return callPollinations(prompt);
        if ("openrouter".equals(prov)) return callOpenRouter(Models.openRouterKey, prompt);
        if ("groq".equals(prov)) return callGroq(Models.groqKey, prompt);
        return null;
    }

    private static String callGemini(String key, String prompt) {
        String[] models = {"gemini-2.0-flash", "gemini-1.5-flash"};
        for (String m : models) {
            try {
                JSONObject body = new JSONObject().put("contents",
                        new JSONArray().put(new JSONObject().put("parts",
                                new JSONArray().put(new JSONObject().put("text", prompt)))));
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

    private static String callPollinations(String prompt) {
        try {
            JSONObject msg = new JSONObject().put("role", "user").put("content", prompt);
            JSONObject body = new JSONObject().put("model", "openai")
                    .put("messages", new JSONArray().put(msg)).put("stream", false);
            String resp = postJson("https://text.pollinations.ai/openai", body.toString(), null);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) { return null; }
    }

    private static String callOpenRouter(String key, String prompt) {
        try {
            JSONObject msg = new JSONObject().put("role", "user").put("content", prompt);
            JSONObject body = new JSONObject().put("model", "google/gemini-2.0-flash-exp:free")
                    .put("messages", new JSONArray().put(msg));
            String resp = postJson("https://openrouter.ai/api/v1/chat/completions", body.toString(), key);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) { return null; }
    }

    private static String callGroq(String key, String prompt) {
        try {
            JSONObject msg = new JSONObject().put("role", "user").put("content", prompt);
            JSONObject body = new JSONObject().put("model", "llama-3.3-70b-versatile")
                    .put("messages", new JSONArray().put(msg));
            String resp = postJson("https://api.groq.com/openai/v1/chat/completions", body.toString(), key);
            if (resp == null) return null;
            JSONObject json = new JSONObject(resp);
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } catch (Exception e) { return null; }
    }

    private static String postJson(String urlStr, String jsonBody, String bearer) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(8000); c.setReadTimeout(12000);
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

    private static String callGoogle(String text) {
        try {
            String q = URLEncoder.encode(text, "UTF-8");
            URL u = new URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=ru&dt=t&q=" + q);
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(7000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (c.getResponseCode() >= 400) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String s; while ((s = br.readLine()) != null) sb.append(s);
            }
            JSONArray root = new JSONArray(sb.toString());
            JSONArray segs = root.getJSONArray(0);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < segs.length(); i++) {
                JSONArray seg = segs.getJSONArray(i);
                if (seg.length() > 0 && !seg.isNull(0)) out.append(seg.getString(0));
            }
            return out.toString().trim();
        } catch (Exception e) { return null; }
    }

    private static String callLibre(String text) {
        String[] mirrors = {
                "https://libretranslate.de/translate",
                "https://translate.argosopentech.com/translate",
                "https://libretranslate.pussthecat.org/translate",
                "https://lt.vern.cc/translate"
        };
        String payload;
        try {
            payload = new JSONObject().put("q", text).put("source", "en")
                    .put("target", "ru").put("format", "text").toString();
        } catch (Exception e) { return null; }

        for (String url : mirrors) {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(4000); c.setReadTimeout(6000);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setDoOutput(true);
                try (OutputStream os = c.getOutputStream()) {
                    os.write(payload.getBytes(StandardCharsets.UTF_8));
                }
                if (c.getResponseCode() >= 400) continue;
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                    String line; while ((line = br.readLine()) != null) sb.append(line);
                }
                JSONObject json = new JSONObject(sb.toString());
                String t = json.optString("translatedText", null);
                if (t != null && !t.trim().isEmpty()) return t;
            } catch (Exception e) { }
        }
        return null;
    }

    private static String callMyMemory(String text) {
        try {
            URL u = new URL("https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(text, "UTF-8") + "&langpair=en|ru");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(5000); c.setReadTimeout(6000);
            if (c.getResponseCode() >= 400) return null;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = br.readLine()) != null) sb.append(line);
                String resp = sb.toString();
                int i = resp.indexOf("\"translatedText\":\"");
                if (i >= 0) {
                    int st = i + 18, en = resp.indexOf("\"", st);
                    if (en > st) return resp.substring(st, en);
                }
            }
        } catch (Exception e) { }
        return null;
    }
}
