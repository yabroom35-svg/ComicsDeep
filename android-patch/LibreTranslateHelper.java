package com.comicreader.app;

import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class LibreTranslateHelper {

    private static final String[] MIRRORS = {
            "https://libretranslate.de/translate",
            "https://translate.argosopentech.com/translate",
            "https://libretranslate.pussthecat.org/translate",
            "https://lt.vern.cc/translate",
            "https://trans.zillyhuhn.com/translate",
            "https://translate.fedilab.app/translate"
    };

    public static String translate(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String payload;
        try {
            JSONObject body = new JSONObject();
            body.put("q", text);
            body.put("source", "en");
            body.put("target", "ru");
            body.put("format", "text");
            payload = body.toString();
        } catch (Exception e) {
            return null;
        }

        for (String urlStr : MIRRORS) {
            String res = callMirror(urlStr, payload);
            if (res != null && !res.trim().isEmpty()) return res.trim();
        }
        return null;
    }

    private static String callMirror(String urlStr, String payload) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(7000);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 ComicReader");
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code >= 400) return null;
            InputStream is = conn.getInputStream();
            if (is == null) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject json = new JSONObject(sb.toString());
            if (json.has("translatedText")) {
                return json.optString("translatedText", null);
            }
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
