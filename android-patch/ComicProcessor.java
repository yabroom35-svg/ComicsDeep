package com.comicreader.app;

import android.graphics.*;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.Base64;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognizer;

import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class ComicProcessor {

    public static class Bubble {
        public RectF rect;
        public String translatedText;
        public int bgColor;
        public int textColor;
    }

    public static class Page {
        public Bitmap bitmap;
        public List<Bubble> bubbles = new ArrayList<>();
    }

    public interface SummaryCallback {
        void onDone(String text, boolean isError);
    }

    public static Translator createTranslator() {
        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN)
                .build();
        return Translation.getClient(options);
    }

    public static Page translateBitmap(Bitmap original, TextRecognizer recognizer, Translator translator) throws Exception {
        Page page = new Page();
        Bitmap workBitmap = original;
        int maxW = 1400;
        if (original.getWidth() > maxW) {
            int nh = Math.max(1, Math.round(original.getHeight() * ((float) maxW / original.getWidth())));
            workBitmap = Bitmap.createScaledBitmap(original, maxW, nh, true);
        }

        Bitmap mutable = workBitmap.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(mutable);

        int sliceH = 1500;
        int overlap = 320;
        int totalH = workBitmap.getHeight();
        int width = workBitmap.getWidth();

        List<Bubble> bubbles = new ArrayList<>();
        int yStart = 0;
        while (yStart < totalH) {
            int yEnd = Math.min(totalH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 20) break;

            Bitmap slice = Bitmap.createBitmap(workBitmap, 0, yStart, width, h);
            InputImage inputImage = InputImage.fromBitmap(slice, 0);
            Text text = Tasks.await(recognizer.process(inputImage));

            for (Text.TextBlock block : text.getTextBlocks()) {
                Rect blockBox = block.getBoundingBox();
                if (blockBox == null) continue;

                boolean touchesTop = yStart > 0 && blockBox.top <= 4;
                boolean touchesBottom = yEnd < totalH && blockBox.bottom >= h - 4;
                if (touchesTop || touchesBottom) continue;

                String blockText = block.getText().replace("\n", " ").trim();
                if (blockText.length() < 2 || isMostlyCyrillic(blockText)) continue;

                String translated = Tasks.await(translator.translate(blockText));
                if (translated == null || translated.trim().isEmpty()) continue;

                RectF rect = new RectF(
                        blockBox.left,
                        blockBox.top + yStart,
                        blockBox.right,
                        blockBox.bottom + yStart
                );

                float pad = Math.max(4f, Math.min(12f, rect.height() * 0.08f));
                rect.set(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad);
                rect.left = Math.max(0, rect.left);
                rect.top = Math.max(0, rect.top);
                rect.right = Math.min(mutable.getWidth(), rect.right);
                rect.bottom = Math.min(mutable.getHeight(), rect.bottom);

                int bgColor = estimateDominantColor(mutable, rect);
                int textColor = isLightColor(bgColor) ? Color.parseColor("#111111") : Color.WHITE;

                Paint erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                erasePaint.setColor(bgColor);
                canvas.drawRoundRect(rect, 10f, 10f, erasePaint);
                drawFittedText(canvas, rect, translated, textColor);

                Bubble bi = new Bubble();
                bi.rect = rect;
                bi.translatedText = translated;
                bi.bgColor = bgColor;
                bi.textColor = textColor;
                bubbles.add(bi);
            }

            if (yEnd >= totalH) break;
            yStart = yEnd - overlap;
        }

        page.bitmap = mutable;
        page.bubbles = bubbles;
        return page;
    }

    private static boolean isMostlyCyrillic(String s) {
        int cyr = 0, lat = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
        }
        return cyr > lat;
    }

    private static int estimateDominantColor(Bitmap bmp, RectF rect) {
        int left = Math.max(0, (int) rect.left);
        int top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right);
        int bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) return Color.WHITE;

        Map<Integer, Integer> hist = new HashMap<>();
        int stepX = Math.max(1, (right - left) / 28);
        int stepY = Math.max(1, (bottom - top) / 28);
        for (int x = left; x <= right; x += stepX) {
            for (int y = top; y <= bottom; y += stepY) {
                int c = bmp.getPixel(x, y);
                int qr = (Color.red(c) >> 5) << 5;
                int qg = (Color.green(c) >> 5) << 5;
                int qb = (Color.blue(c) >> 5) << 5;
                int key = Color.rgb(qr, qg, qb);
                hist.put(key, hist.getOrDefault(key, 0) + 1);
            }
        }
        int best = Color.WHITE;
        int bestCount = -1;
        for (Map.Entry<Integer, Integer> e : hist.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }

    private static boolean isLightColor(int color) {
        double lum = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
        return lum > 135;
    }

    public static void drawFittedText(Canvas canvas, RectF rect, String text, int textColor) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(24f, rect.width() - 8f);
        float maxH = Math.max(16f, rect.height() - 6f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        tp.setTextAlign(Paint.Align.CENTER);

        StaticLayout bestLayout = null;
        float startSize = Math.min(34f, maxH * 0.8f);
        for (float sz = startSize; sz >= 8f; sz -= 1.2f) {
            tp.setTextSize(sz);
            StaticLayout layout = new StaticLayout(text, tp, (int) maxW, Layout.Alignment.ALIGN_CENTER, 1.0f, 0f, false);
            bestLayout = layout;
            if (layout.getHeight() <= maxH) break;
        }
        if (bestLayout == null) return;

        canvas.save();
        float tx = rect.left + (rect.width() - maxW) / 2f;
        float ty = rect.top + (rect.height() - bestLayout.getHeight()) / 2f;
        if (ty < rect.top) ty = rect.top;
        canvas.translate(tx, ty);
        bestLayout.draw(canvas);
        canvas.restore();
    }

    public static Bitmap downloadBitmap(String imageUrl, String ua, String cookie, String referer) {
        try {
            URL url = new URL(imageUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            if (ua != null) conn.setRequestProperty("User-Agent", ua);
            if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
            if (referer != null) conn.setRequestProperty("Referer", referer);
            if (conn.getResponseCode() >= 400) return null;
            InputStream is = conn.getInputStream();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
            byte[] bytes = baos.toByteArray();
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    public static void requestCharacterSummary(String apiKey, Bitmap crop, SummaryCallback cb) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            crop.compress(Bitmap.CompressFormat.JPEG, 80, baos);
            String base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);

            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=" + apiKey);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);

            String jsonBody = "{\"contents\":[{\"parts\":[" +
                    "{\"text\":\"Это персонаж из комикса. Кратко опиши его на русском: имя (если видно), кто это, способности и роль (3-5 предложений).\"}," +
                    "{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"" + base64 + "\"}}" +
                    "]}]}";

            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);

            String responseStr = sb.toString();
            String summary;
            try {
                JSONObject json = new JSONObject(responseStr);
                summary = json.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .getString("text");
                cb.onDone(summary, false);
            } catch (Exception parseErr) {
                cb.onDone("Ответ API: " + responseStr, true);
            }
        } catch (Exception e) {
            cb.onDone("Ошибка Gemini: " + e.getMessage(), true);
        }
    }
}
