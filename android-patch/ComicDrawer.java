package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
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

    private static void clamp(RectF r, int w, int h) {
        r.left = Math.max(0, r.left);
        r.top = Math.max(0, r.top);
        r.right = Math.min(w, r.right);
        r.bottom = Math.min(h, r.bottom);
    }

    private static String translateText(String text, Translator tr) {
        try {
            String res = Tasks.await(tr.translate(text));
            if (res != null && !res.trim().isEmpty()) return res;
        } catch (Exception e) { }
        try {
            String enc = URLEncoder.encode(text, "UTF-8");
            URL url = new URL("https://api.mymemory.translated.net/get?q=" + enc + "&langpair=en|ru");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() < 400) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                    String resp = sb.toString();
                    int idx = resp.indexOf("\"translatedText\":\"");
                    if (idx >= 0) {
                        int start = idx + 18;
                        int end = resp.indexOf("\"", start);
                        if (end > start) return resp.substring(start, end);
                    }
                }
            }
        } catch (Exception e) { }
        return text;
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
                Rect blockBox = block.getBoundingBox();
                if (blockBox == null) continue;

                int absTop = blockBox.top + yStart;
                int absBottom = blockBox.bottom + yStart;
                int margin = overlap / 2;

                if (yStart > 0 && absTop < yStart + margin) continue;
                if (yEnd < totalH && absBottom > yEnd - margin) continue;

                StringBuilder sb = new StringBuilder();
                RectF blockRect = null;
                List<RectF> lineRects = new ArrayList<>();

                for (Text.Line line : block.getLines()) {
                    Rect lb = line.getBoundingBox();
                    if (lb == null) continue;
                    RectF lr = new RectF(lb.left, lb.top + yStart, lb.right, lb.bottom + yStart);
                    clamp(lr, out.getWidth(), out.getHeight());
                    lineRects.add(lr);
                    if (blockRect == null) blockRect = new RectF(lr);
                    else blockRect.union(lr);
                    String lt = line.getText();
                    if (lt != null) sb.append(lt).append(" ");
                }
                if (blockRect == null) continue;

                String blockText = sb.toString().replace("\n", " ").trim();
                if (blockText.length() < 2 || isCyrillic(blockText)) continue;

                String translated = translateText(blockText, tr);
                if (translated == null || translated.trim().isEmpty()) continue;

                int bgBlock = ComicDrawer.sampleRingBg(out, blockRect);

                for (RectF lr : lineRects) {
                    RectF tight = new RectF(lr);
                    tight.inset(-2.5f, -2.5f);
                    clamp(tight, out.getWidth(), out.getHeight());
                    ComicDrawer.eraseRect(canvas, tight, bgBlock);
                }

                float padX = Math.min(12f, blockRect.width() * 0.14f);
                float padY = Math.min(10f, blockRect.height() * 0.18f);
                blockRect.inset(-padX, -padY);
                clamp(blockRect, out.getWidth(), out.getHeight());

                int bg = ComicDrawer.sampleRingBg(out, blockRect);
                int fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;

                ComicDrawer.eraseRect(canvas, blockRect, bg);
                ComicDrawer.drawComicText(canvas, blockRect, translated, fg);

                Models.Bubble b = new Models.Bubble();
                b.rect = blockRect;
                b.translatedText = translated;
                b.bgColor = bg;
                b.textColor = fg;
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
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            if (ua != null) conn.setRequestProperty("User-Agent", ua);
            if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
            if (ref != null) conn.setRequestProperty("Referer", ref);
            if (conn.getResponseCode() >= 400) return null;
            try (InputStream is = conn.getInputStream(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                byte[] data = baos.toByteArray();
                return BitmapFactory.decodeByteArray(data, 0, data.length);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
