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

        float sc = W < 1800 ? 1.5f : 1.0f;
        Bitmap ocr = sc > 1.01f ? Bitmap.createScaledBitmap(out, Math.round(W * sc), Math.round(H * sc), true) : out;
        int ocrW = ocr.getWidth(), ocrH = ocr.getHeight();

        List<List<ComicLineGrouper.LineData>> blocks = new ArrayList<>();
        int sliceH = 1400, overlap = 280, step = sliceH - overlap;

        for (int yStart = 0; yStart < ocrH; yStart += step) {
            int yEnd = Math.min(ocrH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 24) break;
            int accMin = yStart == 0 ? 0 : yStart + overlap / 2;
            int accMax = yEnd >= ocrH ? ocrH : yEnd - overlap / 2;

            Bitmap slice = Bitmap.createBitmap(ocr, 0, yStart, ocrW, h);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));
            for (Text.TextBlock b : text.getTextBlocks()) {
                Rect bb = b.getBoundingBox();
                if (bb == null) continue;
                float cy = yStart + (bb.top + bb.bottom) / 2f;
                if (cy < accMin || cy >= accMax) continue;
                List<ComicLineGrouper.LineData> bl = new ArrayList<>();
                for (Text.Line ln : b.getLines()) {
                    Rect lb = ln.getBoundingBox();
                    String lt = ln.getText();
                    if (lb == null || lt == null) continue;
                    String clean = lt.replace("\n", " ").trim();
                    if (clean.length() < 2 || ComicLineGrouper.alnum(clean) < 2) continue;
                    RectF r = new RectF(lb.left / sc, (lb.top + yStart) / sc, lb.right / sc, (lb.bottom + yStart) / sc);
                    if (r.width() < 7f || r.height() < 8f) continue;
                    ComicLineGrouper.clamp(r, W, H);
                    bl.add(new ComicLineGrouper.LineData(r, clean));
                }
                if (!bl.isEmpty()) blocks.add(ComicLineGrouper.dedupe(bl));
            }
            if (yEnd >= ocrH) break;
        }

        List<ComicLineGrouper.Group> groups = new ArrayList<>();
        List<Float> hs = new ArrayList<>();
        for (List<ComicLineGrouper.LineData> bl : blocks) {
            for (ComicLineGrouper.Group g : ComicLineGrouper.splitBlock(bl)) {
                if (g.lines.isEmpty()) continue;
                groups.add(g);
                hs.add(g.avgH());
            }
        }
        float medianH = 16f;
        if (!hs.isEmpty()) { Collections.sort(hs); medianH = hs.get(hs.size() / 2); }

        Map<String, String> cache = new HashMap<>();
        List<RectF> occupied = new ArrayList<>();
        Canvas canvas = new Canvas(out);

        for (ComicLineGrouper.Group g : groups) {
            float avgH = g.avgH();
            if (avgH < 8.2f) continue;

            boolean ov = false;
            for (RectF o : occupied) {
                if (!RectF.intersects(o, g.rect)) continue;
                float ix = Math.min(o.right, g.rect.right) - Math.max(o.left, g.rect.left);
                float iy = Math.min(o.bottom, g.rect.bottom) - Math.max(o.top, g.rect.top);
                if (ix > 0 && iy > 0 && ix * iy > g.rect.width() * g.rect.height() * 0.25f) { ov = true; break; }
            }
            if (ov) continue;

            String raw = ComicLineGrouper.joinText(g);
            if (raw.length() < 2 || ComicTextUtils.isPureCyrillic(raw)) continue;

            ComicDrawer.BgInfo bgInfo = ComicDrawer.analyzeBg(out, g.rect);
            List<RectF> obstacles = new ArrayList<>();
            for (ComicLineGrouper.Group o : groups) if (o != g) obstacles.add(o.rect);

            ComicDrawer.Interior inter = null;
            if (bgInfo.uniformity >= 0.42f && Models.isLight(bgInfo.color) && bgInfo.contrast >= 0.015f) {
                inter = ComicDrawer.findInterior(out, g.rect, bgInfo.color, avgH, obstacles);
            }
            boolean inBox = inter != null && inter.found;
            if (ComicTextUtils.isJunk(raw, avgH, medianH, inBox, W, H, g.rect)) continue;

            String translated = ComicTextUtils.translateText(raw, tr, cache);
            if (translated == null || translated.trim().isEmpty()) continue;

            int bg = bgInfo.color;
            int fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;
            boolean whiteBubble = inBox && ComicDrawer.isWhiteish(bg);
            int align = whiteBubble ? 1 : 0;
            RectF drawBox;

            if (inBox) {
                ComicDrawer.erasePixels(out, inter.pixels, bg);
                drawBox = new RectF(inter.box);
                drawBox.inset(3f, 2f);
                ComicLineGrouper.clamp(drawBox, W, H);
                ComicDrawer.drawText(canvas, drawBox, translated, fg, align, avgH, false, 8.5f);
                occupied.add(new RectF(inter.box));
            } else {
                for (ComicLineGrouper.LineData ld : g.lines) {
                    RectF tight = new RectF(ld.rect);
                    tight.inset(-2f, -2f);
                    ComicLineGrouper.clamp(tight, W, H);
                    int lbg = ComicDrawer.sampleRingBg(out, tight);
                    ComicDrawer.eraseRect(canvas, tight, lbg);
                }
                drawBox = new RectF(g.rect);
                drawBox.inset(-3f, -2f);
                ComicLineGrouper.clamp(drawBox, W, H);
                if (bgInfo.uniformity >= 0.55f && Models.isLight(bg)) {
                    ComicDrawer.eraseRect(canvas, drawBox, bg);
                    ComicDrawer.drawText(canvas, drawBox, translated, fg, align, avgH, false, 8.5f);
                } else {
                    ComicDrawer.drawText(canvas, drawBox, translated, fg, align, avgH, true, 8.5f);
                }
                occupied.add(new RectF(drawBox));
            }

            Models.Bubble b = new Models.Bubble();
            b.rect = drawBox; b.translatedText = translated;
            b.bgColor = bg; b.textColor = fg;
            page.bubbles.add(b);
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
