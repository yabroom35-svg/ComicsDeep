package com.comicreader.app;

import android.graphics.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.net.*;
import java.util.*;

public class ComicTranslator {

    public static Translator createTranslator() {
        return Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN).build());
    }

    public static Models.Page translatePage(Bitmap original, TextRecognizer rec, Translator tr) throws Exception {
        Models.Page page = new Models.Page();
        Bitmap out = original;
        if (original.getWidth() > 1600) {
            int nh = Math.max(1, Math.round(original.getHeight() * (1600f / original.getWidth())));
            out = Bitmap.createScaledBitmap(original, 1600, nh, true);
        }
        out = out.copy(Bitmap.Config.ARGB_8888, true);
        int W = out.getWidth(), H = out.getHeight();

        float ocrScale = W < 1800 ? 1.5f : 1.0f;
        Bitmap ocrBmp = ocrScale > 1.01f
                ? Bitmap.createScaledBitmap(out, Math.round(W * ocrScale), Math.round(H * ocrScale), true)
                : out;

        List<ComicLineGrouper.LineData> rawLines = new ArrayList<>();
        int sliceH = 1400, overlap = 280, step = sliceH - overlap;
        int ocrH = ocrBmp.getHeight(), ocrW = ocrBmp.getWidth();

        for (int yStart = 0; yStart < ocrH; yStart += step) {
            int yEnd = Math.min(ocrH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 24) break;
            int acceptMin = (yStart == 0) ? 0 : yStart + overlap / 2;
            int acceptMax = (yEnd >= ocrH) ? ocrH : yEnd - overlap / 2;

            Bitmap slice = Bitmap.createBitmap(ocrBmp, 0, yStart, ocrW, h);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));
            for (Text.TextBlock block : text.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    Rect lb = line.getBoundingBox();
                    String lt = line.getText();
                    if (lb == null || lt == null) continue;
                    String clean = lt.replace("\n", " ").trim();
                    if (clean.length() < 2 || ComicLineGrouper.alnum(clean) < 2) continue;
                    float cy = yStart + (lb.top + lb.bottom) / 2f;
                    if (cy < acceptMin || cy >= acceptMax) continue;

                    RectF r = new RectF(
                            lb.left / ocrScale,
                            (lb.top + yStart) / ocrScale,
                            lb.right / ocrScale,
                            (lb.bottom + yStart) / ocrScale
                    );
                    if (r.width() < 7f || r.height() < 8f) continue;
                    ComicLineGrouper.clamp(r, W, H);
                    rawLines.add(new ComicLineGrouper.LineData(r, clean));
                }
            }
            if (yEnd >= ocrH) break;
        }

        List<ComicLineGrouper.Group> groups = ComicLineGrouper.groupLines(rawLines);
        List<Float> heights = new ArrayList<>();
        for (ComicLineGrouper.Group g : groups) heights.add(g.avgH());
        float medianH = 16f;
        if (!heights.isEmpty()) {
            Collections.sort(heights);
            medianH = heights.get(heights.size() / 2);
        }

        Map<String, String> cache = new HashMap<>();
        List<RectF> occupied = new ArrayList<>();
        Canvas canvas = new Canvas(out);

        for (ComicLineGrouper.Group g : groups) {
            if (g.lines.isEmpty()) continue;
            float avgH = g.avgH();
            if (avgH < 8f) continue;

            boolean overlapFound = false;
            for (RectF occ : occupied) {
                if (!RectF.intersects(occ, g.rect)) continue;
                float ix = Math.min(occ.right, g.rect.right) - Math.max(occ.left, g.rect.left);
                float iy = Math.min(occ.bottom, g.rect.bottom) - Math.max(occ.top, g.rect.top);
                float inter = Math.max(0, ix) * Math.max(0, iy);
                if (inter > g.rect.width() * g.rect.height() * 0.15f) {
                    overlapFound = true;
                    break;
                }
            }
            if (overlapFound) continue;

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < g.lines.size(); i++) {
                String t = g.lines.get(i).text;
                if (i > 0) {
                    if (sb.toString().endsWith("-")) sb.setLength(sb.length() - 1);
                    else sb.append(" ");
                }
                sb.append(t);
            }
            String raw = sb.toString().trim();
            if (raw.length() < 2 || ComicTextUtils.isPureCyrillic(raw)) continue;

            ComicDrawer.BgInfo bgInfo = ComicDrawer.analyzeBg(out, g.rect);
            boolean uniformLight = bgInfo.uniformity >= 0.40f && Models.isLight(bgInfo.color);
            if (ComicTextUtils.isSfxOrLogo(raw, avgH, medianH, uniformLight)) continue;

            if (!uniformLight) {
                int words = raw.split("\\s+").length;
                String low = raw.toLowerCase(Locale.ROOT);
                if (g.rect.top < H * 0.06f && g.rect.width() > W * 0.4f && avgH < 12f) continue;
                if (g.rect.bottom > H * 0.93f && (low.contains("marvel") || low.contains("www.") || low.contains("rights reserved"))) continue;
                if (words < 3 && raw.length() < 15) continue;
            }

            String translated = ComicTextUtils.translateText(raw, tr, cache);
            if (translated == null || translated.trim().isEmpty()) continue;

            int align = ComicLineGrouper.detectAlign(g);
            int fg;
            RectF drawBox = new RectF(g.rect);
            float padX = Math.min(5f, avgH * 0.26f);
            float padY = Math.min(4f, avgH * 0.22f);
            drawBox.inset(-padX, -padY);
            ComicLineGrouper.clamp(drawBox, W, H);

            if (uniformLight) {
                int bg = bgInfo.color;
                fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;
                // Полностью затираем и чёрные английские буквы, и фон под ними
                ComicDrawer.eraseRect(canvas, drawBox, bg);
                ComicDrawer.drawComicText(canvas, drawBox, translated, fg, avgH, align, false, 7.5f);
            } else {
                for (ComicLineGrouper.LineData ld : g.lines) {
                    RectF tight = new RectF(ld.rect);
                    tight.inset(-2f, -2f);
                    ComicLineGrouper.clamp(tight, W, H);
                    int lbg = ComicDrawer.sampleRingBg(out, tight);
                    ComicDrawer.eraseRect(canvas, tight, lbg);
                }
                int lbg = ComicDrawer.sampleRingBg(out, g.rect);
                fg = Models.isLight(lbg) ? Color.parseColor("#111111") : Color.WHITE;
                ComicDrawer.drawComicText(canvas, drawBox, translated, fg, avgH, align, true, 7.5f);
            }

            Models.Bubble b = new Models.Bubble();
            b.rect = drawBox;
            b.translatedText = translated;
            b.bgColor = bgInfo.color;
            b.textColor = fg;
            page.bubbles.add(b);
            occupied.add(new RectF(drawBox));
        }

        page.bitmap = out;
        return page;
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
}
