package com.comicreader.app;

import android.graphics.*;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class ComicTranslator {

    static class LineData {
        RectF rect;
        String text;
        LineData(RectF r, String t) { rect = r; text = t; }
    }

    static class Group {
        RectF rect = new RectF();
        List<LineData> lines = new ArrayList<>();
        float sumH = 0f, sumW = 0f, minLeft = Float.MAX_VALUE, maxLeft = -Float.MAX_VALUE;
        float minRight = Float.MAX_VALUE, maxRight = -Float.MAX_VALUE;
        void add(LineData l) {
            if (lines.isEmpty()) rect.set(l.rect); else rect.union(l.rect);
            lines.add(l); sumH += l.rect.height(); sumW += l.rect.width();
            minLeft = Math.min(minLeft, l.rect.left);
            maxLeft = Math.max(maxLeft, l.rect.left);
            minRight = Math.min(minRight, l.rect.right);
            maxRight = Math.max(maxRight, l.rect.right);
        }
        float avgH() { return lines.isEmpty() ? 16f : sumH / lines.size(); }
        float avgW() { return lines.isEmpty() ? 80f : sumW / lines.size(); }
    }

    public static Translator createTranslator() {
        return Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN).build());
    }

    private static int alnum(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) n++;
        return n;
    }

    private static String normalize(String s) {
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        int lat = 0, cyr = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
            else if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
        }
        if (cyr > 0 && lat > 0) {
            StringBuilder sb = new StringBuilder(s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                switch (c) {
                    case 'А': sb.append('A'); break; case 'В': sb.append('B'); break;
                    case 'Е': sb.append('E'); break; case 'К': sb.append('K'); break;
                    case 'М': sb.append('M'); break; case 'Н': sb.append('H'); break;
                    case 'О': sb.append('O'); break; case 'Р': sb.append('P'); break;
                    case 'С': sb.append('C'); break; case 'Т': sb.append('T'); break;
                    case 'У': sb.append('Y'); break; case 'Х': sb.append('X'); break;
                    case 'а': sb.append('a'); break; case 'е': sb.append('e'); break;
                    case 'о': sb.append('o'); break; case 'р': sb.append('p'); break;
                    case 'с': sb.append('c'); break; case 'у': sb.append('y'); break;
                    case 'х': sb.append('x'); break;
                    default: sb.append(c);
                }
            }
            s = sb.toString();
        }
        s = s.replaceAll("(?<=\\w)0(?=\\w)", "O");
        s = s.replaceAll("(?<=\\w)1(?=\\w)", "I");
        s = s.replaceAll("(?i)RPOEESSOR|PROEESSOR", "PROFESSOR");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    private static boolean isPureCyrillic(String s) {
        int cyr = 0, lat = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
        }
        return cyr >= 2 && lat == 0;
    }

    private static boolean isUntranslated(String s) {
        if (s == null || s.trim().isEmpty()) return true;
        int lat = 0, cyr = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
            else if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
        }
        return lat >= 4 && cyr < Math.max(2, lat * 0.15f);
    }

    private static boolean isSfx(String raw, float avgH, float medianH) {
        String t = raw.trim();
        if (t.matches("(?i)^(krak|bam|boom|crash|bang|pow|zap|thwip|snikt|whoosh|slam|wham|clang|kaboom|blam|fwoosh|thud|smash|crack|rip|snap|poof)[!?.]*$")) return true;
        boolean allCaps = t.equals(t.toUpperCase(Locale.ROOT)) && t.matches(".*[A-Z].*");
        if (allCaps && t.length() <= 5 && avgH > medianH * 1.7f) return true;
        return false;
    }

    private static String translateText(String raw, Translator tr, Map<String, String> cache) {
        String norm = normalize(raw);
        if (norm.length() < 2 || isPureCyrillic(norm)) return null;
        String cached = cache.get(norm);
        if (cached != null) return cached.isEmpty() ? null : cached;

        String ml = null, g = null;
        if (Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(norm);
            if (g != null && !isUntranslated(g)) {
                cache.put(norm, g);
                return g;
            }
        }
        try {
            ml = Tasks.await(tr.translate(norm));
        } catch (Exception e) { }
        if (ml != null && !isUntranslated(ml)) {
            cache.put(norm, ml);
            return ml;
        }
        if (!Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(norm);
            if (g != null && !isUntranslated(g)) {
                cache.put(norm, g);
                return g;
            }
        }
        String best = (g != null && g.length() > (ml != null ? ml.length() : 0)) ? g : ml;
        cache.put(norm, best != null ? best : "");
        return best;
    }

    private static int detectAlign(Group g) {
        if (g.lines.size() < 2) return 1;
        float avgH = g.avgH();
        float leftVar = g.maxLeft - g.minLeft;
        float rightVar = g.maxRight - g.minRight;
        if (leftVar < avgH * 0.35f && rightVar > avgH * 0.6f) return 0;
        if (rightVar < avgH * 0.35f && leftVar > avgH * 0.6f) return 2;
        return 1;
    }

    private static void clamp(RectF r, int w, int h) {
        r.left = Math.max(0, r.left);
        r.top = Math.max(0, r.top);
        r.right = Math.min(w, r.right);
        r.bottom = Math.min(h, r.bottom);
    }

    private static List<Group> splitBlockToGroups(List<LineData> lines) {
        List<Group> res = new ArrayList<>();
        if (lines.isEmpty()) return res;
        Collections.sort(lines, (a, b) -> a.rect.top != b.rect.top
                ? Float.compare(a.rect.top, b.rect.top) : Float.compare(a.rect.left, b.rect.left));

        Group cur = new Group();
        cur.add(lines.get(0));
        for (int i = 1; i < lines.size(); i++) {
            LineData ln = lines.get(i);
            float curH = cur.avgH(), curW = cur.avgW();
            float hRatio = ln.rect.height() / Math.max(1f, curH);
            float dy = ln.rect.top - cur.rect.bottom;
            float ovX = Math.min(ln.rect.right, cur.rect.right) - Math.max(ln.rect.left, cur.rect.left);
            float minW = Math.min(ln.rect.width(), curW);
            float maxW = Math.max(ln.rect.width(), curW);
            boolean sameGroup = hRatio >= 0.7f && hRatio <= 1.4f
                    && dy >= -ln.rect.height() * 0.3f
                    && dy <= Math.max(curH * 1.25f, 14f)
                    && ovX > minW * 0.15f
                    && !(maxW / Math.max(1f, minW) > 2.1f && ovX < minW * 0.35f);
            if (sameGroup) {
                cur.add(ln);
            } else {
                res.add(cur);
                cur = new Group();
                cur.add(ln);
            }
        }
        res.add(cur);
        return res;
    }

    public static Models.Page translatePage(Bitmap original, TextRecognizer rec, Translator tr) throws Exception {
        Models.Page page = new Models.Page();
        Bitmap work = original;
        if (original.getWidth() > 1600) {
            int nh = Math.max(1, Math.round(original.getHeight() * (1600f / original.getWidth())));
            work = Bitmap.createScaledBitmap(original, 1600, nh, true);
        }
        Bitmap out = work.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(out);
        int totalH = work.getHeight(), width = work.getWidth();

        List<Group> groups = new ArrayList<>();
        List<Float> heights = new ArrayList<>();

        int sliceH = 1500, overlap = 320, step = sliceH - overlap;
        for (int yStart = 0; yStart < totalH; yStart += step) {
            int yEnd = Math.min(totalH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 24) break;
            int acceptMin = (yStart == 0) ? 0 : yStart + overlap / 2;
            int acceptMax = (yEnd >= totalH) ? totalH : yEnd - overlap / 2;

            Bitmap slice = Bitmap.createBitmap(work, 0, yStart, width, h);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));

            for (Text.TextBlock block : text.getTextBlocks()) {
                Rect bb = block.getBoundingBox();
                if (bb == null) continue;
                float bcy = yStart + (bb.top + bb.bottom) / 2f;
                if (bcy < acceptMin || bcy >= acceptMax) continue;

                List<LineData> blines = new ArrayList<>();
                for (Text.Line line : block.getLines()) {
                    Rect lb = line.getBoundingBox();
                    String lt = line.getText();
                    if (lb == null || lt == null) continue;
                    String clean = lt.replace("\n", " ").trim();
                    if (clean.length() < 2 || alnum(clean) < 2) continue;
                    RectF r = new RectF(lb.left, lb.top + yStart, lb.right, lb.bottom + yStart);
                    if (r.width() < 7f || r.height() < 8f) continue;
                    clamp(r, out.getWidth(), out.getHeight());
                    blines.add(new LineData(r, clean));
                    heights.add(r.height());
                }
                if (!blines.isEmpty()) groups.addAll(splitBlockToGroups(blines));
            }
            if (yEnd >= totalH) break;
        }

        float medianH = 18f;
        if (!heights.isEmpty()) {
            Collections.sort(heights);
            medianH = heights.get(heights.size() / 2);
        }

        Map<String, String> cache = new HashMap<>();

        for (Group g : groups) {
            if (g.lines.isEmpty()) continue;
            float avgH = g.avgH();
            if (avgH < 8.5f) continue;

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
            if (raw.length() < 2 || isSfx(raw, avgH, medianH)) continue;
            if (isPureCyrillic(raw)) continue;

            ComicDrawer.BgInfo bgInfo = ComicDrawer.analyzeBg(out, g.rect);
            if (bgInfo.contrast < 0.02f) continue;

            String translated = translateText(raw, tr, cache);
            if (translated == null || translated.trim().isEmpty()) continue;

            int align = detectAlign(g);
            boolean uniform = bgInfo.uniformity >= 0.50f;
            int bg = bgInfo.color;
            int fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;

            RectF drawRect = new RectF(g.rect);
            if (uniform) {
                int maxExp = (int) Math.min(60f, avgH * 1.3f);
                drawRect = ComicDrawer.expandUniform(out, g.rect, bg, maxExp);
                ComicDrawer.eraseRect(canvas, drawRect, bg);
                ComicDrawer.drawComicText(canvas, drawRect, translated, fg, avgH, align, false);
            } else {
                for (LineData ld : g.lines) {
                    RectF tight = new RectF(ld.rect);
                    tight.inset(-2f, -2f);
                    clamp(tight, out.getWidth(), out.getHeight());
                    int lbg = ComicDrawer.sampleRingBg(out, tight);
                    ComicDrawer.eraseRect(canvas, tight, lbg);
                }
                float pad = Math.min(6f, avgH * 0.25f);
                drawRect.inset(-pad, -pad);
                clamp(drawRect, out.getWidth(), out.getHeight());
                ComicDrawer.drawComicText(canvas, drawRect, translated, fg, avgH, align, true);
            }

            Models.Bubble b = new Models.Bubble();
            b.rect = drawRect;
            b.translatedText = translated;
            b.bgColor = bg;
            b.textColor = fg;
            page.bubbles.add(b);
        }

        page.bitmap = out;
        return page;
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
