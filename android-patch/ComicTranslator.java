package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Base64;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class ComicTranslator {

    public static Translator createTranslator() {
        TranslatorOptions opt = new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN)
                .build();
        return Translation.getClient(opt);
    }

    public static Models.Page translatePage(Bitmap original, TextRecognizer rec, Translator tr) throws Exception {
        Models.Page page = new Models.Page();
        Bitmap work = original;
        int maxW = 1400;
        if (original.getWidth() > maxW) {
            int nh = Math.max(1, Math.round(original.getHeight() * ((float) maxW / original.getWidth())));
            work = Bitmap.createScaledBitmap(original, maxW, nh, true);
        }
        Bitmap out = work.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(out);

        int sliceH = 1300, overlap = 260;
        int totalH = work.getHeight(), width = work.getWidth();
        List<Models.Bubble> bubbles = new ArrayList<>();

        int yStart = 0;
        while (yStart < totalH) {
            int yEnd = Math.min(totalH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 20) break;

            Bitmap slice = Bitmap.createBitmap(work, 0, yStart, width, h);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));

            for (Text.TextBlock block : text.getTextBlocks()) {
                Rect box = block.getBoundingBox();
                if (box == null) continue;
                if ((yStart > 0 && box.top <= 6) || (yEnd < totalH && box.bottom >= h - 6)) continue;

                String blockText = block.getText().replace("\n", " ").trim();
                if (blockText.length() < 2 || isCyrillic(blockText)) continue;

                String translated = Tasks.await(tr.translate(blockText));
                if (translated == null || translated.trim().isEmpty()) continue;

                RectF rect = new RectF(box.left, box.top + yStart, box.right, box.bottom + yStart);
                float pad = Math.max(4f, Math.min(10f, rect.height() * 0.08f));
                rect.set(Math.max(0, rect.left - pad), Math.max(0, rect.top - pad),
                        Math.min(out.getWidth(), rect.right + pad), Math.min(out.getHeight(), rect.bottom + pad));

                int bg = ComicDrawer.dominantColor(out, rect);
                int fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;

                ComicDrawer.drawBubble(canvas, rect, translated, bg, fg);

                Models.Bubble b = new Models.Bubble();
                b.rect = rect; b.translatedText = translated; b.bgColor = bg; b.textColor = fg;
                bubbles.add(b);
            }
            if (yEnd >= totalH) break;
            yStart = yEnd - overlap;
        }

        page.bitmap = out;
        page.bubbles = bubbles;
        return page;
    }

    private static boolean isCyrillic(String s) {
        int cyr = 0, lat = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
        }
        return cyr > lat;
    }

    public static Bitmap downloadBitmap(String urlStr, String ua, String cookie, String ref) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(15000); conn.setReadTimeout(20000);
            if (ua != null) conn.setRequestProperty("User-Agent", ua);
            if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
            if (ref != null) conn.setRequestProperty("Referer", ref);
            if (conn.getResponseCode() >= 400) return null;
            try (InputStream is = conn.getInputStream(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                byte[] data = baos.toByteArray();
                return BitmapFactory.decodeByteArray(data, 0, data.length);
            }
        } catch (Exception e) { return null; }
    }

    public static void summarize(String apiKey, Bitmap crop, Models.SummaryCallback cb) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            crop.compress(Bitmap.CompressFormat.JPEG, 80, baos);
            String b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
            HttpURLConnection conn = (HttpURLConnection) new URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=" + apiKey).openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            String body = "{\"contents\":[{\"parts\":[{\"text\":\"Это персонаж из комикса. Кратко опиши его на русском: имя (если видно), кто это, способности и роль (3-5 предложений).\"},{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"" + b64 + "\"}}]}]}";
            try (OutputStream os = conn.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line; while ((line = br.readLine()) != null) sb.append(line);
            }
            String resp = sb.toString();
            try {
                JSONObject json = new JSONObject(resp);
                String text = json.getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
                cb.onDone(text, false);
            } catch (Exception pe) { cb.onDone("Ответ API: " + resp, true); }
        } catch (Exception e) { cb.onDone("Ошибка Gemini: " + e.getMessage(), true); }
    }
}
