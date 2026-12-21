package com.comicreader.app;

import org.json.JSONArray;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public class GoogleTranslator {

    public static String translate(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        try {
            String q = URLEncoder.encode(text.trim(), "UTF-8");
            URL url = new URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=ru&dt=t&q=" + q);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(9000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (conn.getResponseCode() >= 400) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONArray root = new JSONArray(sb.toString());
            JSONArray parts = root.getJSONArray(0);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONArray seg = parts.getJSONArray(i);
                if (seg.length() > 0 && !seg.isNull(0)) out.append(seg.getString(0));
            }
            String res = out.toString().trim();
            return res.isEmpty() ? null : res;
        } catch (Exception e) {
            return null;
        }
    }
}
