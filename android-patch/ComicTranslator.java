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

    static class Block {
        RectF rect = new RectF();
        List<String> texts = new ArrayList<>();
        List<RectF> lineRects = new ArrayList<>();
        String raw = "";
        float avgH = 14f;
        void addLine(String t, RectF r) {
            if (texts.isEmpty()) rect.set(r); else rect.union(r);
            texts.add(t); lineRects.add(r);
        }
        void rebuild(float scaleH) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < texts.size(); i++) {
                if (i > 0) {
                    if (sb.toString().endsWith("-")) sb.setLength(sb.length() - 1);
                    else sb.append(" ");
                }
                sb.append(texts.get(i));
            }
            raw = sb.toString().replaceAll("\\s+", " ").trim();
            avgH = Math.max(8f, scaleH);
        }
    }

    public static Translator createTranslator() {
        return Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN).build());
    }

    private static float overlap(RectF a, RectF b) {
        if (!RectF.intersects(a, b)) return 0f;
        float ix = Math.min(a.right, b.right) - Math.max(a.left, b.left);
        float iy = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top);
        return Math.max(0f, ix) * Math.max(0f, iy);
    }

    private static boolean sameBubble(Bitmap out, Block a, Block b) {
        float avgH = (a.avgH + b.avgH) * 0.5f;
        float dy = Math.max(a.rect.top, b.rect.top) - Math.min(a.rect.bottom, b.rect.bottom);
        if (dy > Math.max(avgH * 2.2f, 24f)) return false;
        float ovX = Math.min(a.rect.right, b.rect.right) - Math.max(a.rect.left, b.rect.left);
        float minW = Math.min(a.rect.width(), b.rect.width());
        if (ovX < -minW * 0.12f) return false;
        if (ovX <= minW * 0.15f && Math.abs(a.rect.centerY() - b.rect.centerY()) < avgH * 1.2f) return false;

        ComicDrawer.BgInfo ca = ComicDrawer.analyzeBg(out, a.rect);
        ComicDrawer.BgInfo cb = ComicDrawer.analyzeBg(out, b.rect);
        if (Math.abs(Color.red(ca.color) - Color.red(cb.color))
                + Math.abs(Color.green(ca.color) - Color.green(cb.color))
                + Math.abs(Color.blue(ca.color) - Color.blue(cb.color)) > 75) return false;
        return true;
    }

    private static RectF expand(RectF r, float d) {
        RectF n = new RectF(r);
        n.inset(-d, -d);
        return n;
    }

    private static void clamp(RectF r, int w, int h) {
        r.left = Math.max(0, r.left); r.top = Math.max(0, r.top);
        r.right = Math.min(w, r.right); r.bottom = Math.min(h, r.bottom);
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
        Bitmap ocr = sc > 1.01f
                ? Bitmap.createScaledBitmap(out, Math.round(W * sc), Math.round(H * sc), true)
                : out;
        int ocrW = ocr.getWidth(), ocrH = ocr.getHeight();

        List<Block> blocks = new ArrayList<>();
        int sliceH = 1500, overlapH = 320, step = sliceH - overlapH;

        for (int yStart = 0; yStart < ocrH; yStart += step) {
            int yEnd = Math.min(ocrH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 24) break;
            int accMin = yStart == 0 ? 0 : yStart + overlapH / 2;
            int accMax = yEnd >= ocrH ? ocrH : yEnd - overlapH / 2;

            Bitmap slice = Bitmap.createBitmap(ocr, 0, yStart, ocrW, h);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));
            for (Text.TextBlock tb : text.getTextBlocks()) {
                Rect bb = tb.getBoundingBox();
                if (bb == null) continue;
                float cy = yStart + (bb.top + bb.bottom) / 2f;
                if (cy < accMin || cy >= accMax) continue;
                Block bl = new Block();
                float sumH = 0f; int cnt = 0;
                for (Text.Line ln : tb.getLines()) {
                    Rect lb = ln.getBoundingBox();
                    String lt = ln.getText();
                    if (lb == null || lt == null) continue;
                    String clean = lt.replace("\n", " ").trim();
                    if (clean.length() < 2) continue;
                    RectF r = new RectF(lb.left / sc, (lb.top + yStart) / sc,
                            lb.right / sc, (lb.bottom + yStart) / sc);
                    if (r.width() < 6f || r.height() < 7f) continue;
                    clamp(r, W, H);
                    bl.addLine(clean, r);
                    sumH += r.height(); cnt++;
                }
                if (bl.texts.isEmpty()) continue;
                bl.rebuild(cnt > 0 ? sumH / cnt : 14f);

                boolean dup = false;
                for (Block e : blocks) {
                    float inter = overlap(e.rect, bl.rect);
                    float minA = Math.min(e.rect.width() * e.rect.height(),
                            bl.rect.width() * bl.rect.height());
                    if (minA > 0 && inter > minA * 0.55f) { dup = true; break; }
                }
                if (!dup) blocks.add(bl);
            }
            if (yEnd >= ocrH) break;
        }

        Collections.sort(blocks, (a, b) -> a.rect.top != b.rect.top
                ? Float.compare(a.rect.top, b.rect.top) : Float.compare(a.rect.left, b.rect.left));

        boolean merged = true;
        while (merged) {
            merged = false;
            for (int i = 0; i < blocks.size() && !merged; i++) {
                for (int j = i + 1; j < blocks.size(); j++) {
                    Block a = blocks.get(i), b = blocks.get(j);
                    if (!sameBubble(out, a, b)) continue;
                    float totalH = a.avgH * a.texts.size() + b.avgH * b.texts.size();
                    for (int k = 0; k < b.texts.size(); k++) {
                        a.texts.add(b.texts.get(k));
                        a.lineRects.add(b.lineRects.get(k));
                        a.rect.union(b.lineRects.get(k));
                    }
                    a.rebuild(totalH / Math.max(1, a.texts.size()));
                    blocks.remove(j);
                    merged = true;
                    break;
                }
            }
        }

        List<Float> hs = new ArrayList<>();
        for (Block b : blocks) hs.add(b.avgH);
        float medianH = 16f;
        if (!hs.isEmpty()) { Collections.sort(hs); medianH = hs.get(hs.size() / 2); }

        Map<String, String> cache = new HashMap<>();
        List<RectF> occupied = new ArrayList<>();
        Canvas canvas = new Canvas(out);

        for (Block b : blocks) {
            if (b.avgH < 8.2f || b.raw.length() < 2) continue;
            if (ComicTextUtils.isPureCyrillic(b.raw)) continue;

            ComicDrawer.BgInfo bgInfo = ComicDrawer.analyzeBg(out, b.rect);
            boolean bubbleColor = ComicDrawer.isBubbleColor(bgInfo.color)
                    && bgInfo.uniformity >= 0.40f;
            ComicDrawer.Interior inter = bubbleColor
                    ? ComicDrawer.findInterior(out, b.rect, bgInfo.color, b.avgH)
                    : null;
            boolean inBox = inter != null && inter.found;

            if (ComicTextUtils.isJunk(b.raw, b.avgH, medianH, inBox, W, H, b.rect)) continue;
            if (!inBox && bgInfo.contrast < 0.025f) continue;

            String translated = ComicTextUtils.translateText(b.raw, tr, cache);
            if (translated == null || translated.trim().isEmpty()) continue;

            int bg;
            if (inBox) {
                bg = bgInfo.color;
            } else {
                int ring = ComicDrawer.sampleRingBg(out, b.rect);
                if (ComicDrawer.isWhiteish(bgInfo.color) && !ComicDrawer.isWhiteish(ring)) bg = ring;
                else if (ComicDrawer.isWhiteish(ring) && !ComicDrawer.isWhiteish(bgInfo.color)) bg = bgInfo.color;
                else bg = bgInfo.color;
            }
            int fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;
            boolean whiteBubble = inBox && ComicDrawer.isWhiteish(bg);
            int align = whiteBubble ? 1 : 0;

            RectF drawBox;
            if (inBox) {
                ComicDrawer.erasePixels(out, inter.pixels, bg);
                RectF eraseBlock = expand(b.rect, 3f);
                clamp(eraseBlock, W, H);
                ComicDrawer.eraseRect(canvas, eraseBlock, bg);

                drawBox = new RectF(inter.box);
                drawBox.inset(3f, 2f);
                clamp(drawBox, W, H);
                if (drawBox.width() < b.rect.width() * 0.7f || drawBox.height() < b.rect.height() * 0.7f) {
                    drawBox = expand(b.rect, 4f);
                    clamp(drawBox, W, H);
                }
                ComicDrawer.drawText(canvas, drawBox, translated, fg, align, b.avgH, false, 6.2f);
            } else {
                for (RectF lr : b.lineRects) {
                    RectF tight = expand(lr, 2f);
                    clamp(tight, W, H);
                    ComicDrawer.eraseRect(canvas, tight, bg);
                }
                drawBox = expand(b.rect, 3f);
                clamp(drawBox, W, H);
                boolean stroke = bgInfo.uniformity < 0.55f;
                ComicDrawer.drawText(canvas, drawBox, translated, fg, align, b.avgH, stroke, 6.2f);
            }

            boolean ov = false;
            for (RectF o : occupied) {
                float interArea = overlap(o, drawBox);
                if (interArea > drawBox.width() * drawBox.height() * 0.25f) { ov = true; break; }
            }
            if (!ov) {
                occupied.add(new RectF(drawBox));
                Models.Bubble bb = new Models.Bubble();
                bb.rect = drawBox;
                bb.translatedText = translated;
                bb.bgColor = bg;
                bb.textColor = fg;
                page.bubbles.add(bb);
            }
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
            try (InputStream is = conn.getInputStream();
                 ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                byte[] data = baos.toByteArray();
                return BitmapFactory.decodeByteArray(data, 0, data.length);
            }
        } catch (Exception e) { return null; }
    }
}
