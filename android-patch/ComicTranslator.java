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
        float height() { return rect.height(); }
        float width() { return rect.width(); }
        float centerX() { return rect.centerX(); }
        LineData(RectF r, String t) { rect = r; text = t; }
    }

    static class Group {
        RectF rect = new RectF();
        List<LineData> lines = new ArrayList<>();
        LineData lastLine;
        float minLeft = Float.MAX_VALUE, maxLeft = -Float.MAX_VALUE;
        float minRight = Float.MAX_VALUE, maxRight = -Float.MAX_VALUE;
        float sumH = 0f, sumW = 0f;

        void add(LineData l) {
            if (lines.isEmpty()) rect.set(l.rect); else rect.union(l.rect);
            lines.add(l);
            lastLine = l;
            sumH += l.rect.height();
            sumW += l.rect.width();
            minLeft = Math.min(minLeft, l.rect.left);
            maxLeft = Math.max(maxLeft, l.rect.left);
            minRight = Math.min(minRight, l.rect.right);
            maxRight = Math.max(maxRight, l.rect.right);
        }
        float avgH() { return lines.isEmpty() ? 16f : sumH / lines.size(); }
        float avgW() { return lines.isEmpty() ? 80f : sumW / lines.size(); }
        float centerX() { return rect.centerX(); }
    }

    private static final String[][] GLOSSARY = new String[][]{
            {"Professor Charles Xavier", "[[P_XAVIER]]"},
            {"Charles Xavier", "[[P_XAVIER]]"},
            {"Professor X", "[[P_XAVIER]]"},
            {"Kitty Pryde", "[[KITTY]]"},
            {"Katherine Pryde", "[[KITTY]]"},
            {"Kurt Wagner", "[[NIGHTCRAWLER]]"},
            {"Nightcrawler", "[[NIGHTCRAWLER]]"},
            {"Piotr Rasputin", "[[COLOSSUS]]"},
            {"Peter Rasputin", "[[COLOSSUS]]"},
            {"Colossus", "[[COLOSSUS]]"},
            {"Ororo Munroe", "[[ORORO]]"},
            {"Ororo", "[[ORORO]]"},
            {"Storm", "[[STORM]]"},
            {"Wolverine", "[[WOLVERINE]]"},
            {"Logan", "[[WOLVERINE]]"},
            {"Cyclops", "[[CYCLOPS]]"},
            {"Jean Grey", "[[JEANGREY]]"},
            {"Rogue", "[[ROGUE]]"},
            {"Gambit", "[[GAMBIT]]"},
            {"Magneto", "[[MAGNETO]]"},
            {"Shi'ar", "[[SHIAR]]"},
            {"Starjammers", "[[STARJAMMERS]]"},
            {"Danger Room", "[[DANGERROOM]]"},
            {"X-Men", "[[XMEN]]"},
            {"X-Mansion", "[[XMANSION]]"},
            {"Sentinels", "[[SENTINELS]]"},
            {"Sentinel", "[[SENTINEL]]"},
            {"Cerebro", "[[CEREBRO]]"}
    };

    private static final Map<String, String> GLOSSARY_RU = new HashMap<>();
    static {
        GLOSSARY_RU.put("[[P_XAVIER]]", "Профессор Чарльз Ксавьер");
        GLOSSARY_RU.put("[[KITTY]]", "Китти Прайд");
        GLOSSARY_RU.put("[[NIGHTCRAWLER]]", "Ночной Змей");
        GLOSSARY_RU.put("[[COLOSSUS]]", "Колосс");
        GLOSSARY_RU.put("[[ORORO]]", "Ороро");
        GLOSSARY_RU.put("[[STORM]]", "Шторм");
        GLOSSARY_RU.put("[[WOLVERINE]]", "Росомаха");
        GLOSSARY_RU.put("[[CYCLOPS]]", "Циклоп");
        GLOSSARY_RU.put("[[JEANGREY]]", "Джин Грей");
        GLOSSARY_RU.put("[[ROGUE]]", "Роуг");
        GLOSSARY_RU.put("[[GAMBIT]]", "Гамбит");
        GLOSSARY_RU.put("[[MAGNETO]]", "Магнето");
        GLOSSARY_RU.put("[[SHIAR]]", "Ши'ар");
        GLOSSARY_RU.put("[[STARJAMMERS]]", "Звёздные Мстители");
        GLOSSARY_RU.put("[[DANGERROOM]]", "Комната Опасностей");
        GLOSSARY_RU.put("[[XMEN]]", "Люди Икс");
        GLOSSARY_RU.put("[[XMANSION]]", "Особняк Икс");
        GLOSSARY_RU.put("[[SENTINELS]]", "Стражи");
        GLOSSARY_RU.put("[[SENTINEL]]", "Страж");
        GLOSSARY_RU.put("[[CEREBRO]]", "Церебро");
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

    private static String cleanOcr(String s) {
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("(?i)\\bRPOEESSOR\\b|\\bPROEESSOR\\b|\\bPROFESSQR\\b", "PROFESSOR");
        s = s.replaceAll("(?i)\\bOroro\\b", "Ororo");
        s = s.replaceAll("(?<=\\w)1(?=\\w)", "I");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    private static String protectGlossary(String s) {
        String res = s;
        for (String[] pair : GLOSSARY) {
            res = res.replaceAll("(?i)\\b" + java.util.regex.Pattern.quote(pair[0]) + "\\b", pair[1]);
        }
        return res;
    }

    private static String restoreGlossary(String s) {
        String res = s;
        for (Map.Entry<String, String> e : GLOSSARY_RU.entrySet()) {
            res = res.replace(e.getKey(), e.getValue());
        }
        res = res.replace("Креально близко", "Довольно близко");
        res = res.replace("Огоро", "Ороро");
        res = res.replace("есть чена", "есть шанс");
        return res;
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

    private static boolean isSfxOrLogo(String raw, float avgH, float medianH, boolean inBubble) {
        String t = raw.trim();
        String low = t.toLowerCase(Locale.ROOT);
        if (low.matches("^(krak|bam|boom|crash|bang|pow|zap|thwip|snikt|whoosh|slam|wham|clang|kaboom|blam|fwoosh|thud|smash|crack|rip|snap|poof|good shot)[!?.]*$")) return true;
        if (low.equals("x-men") || low.equals("xmen") || low.equals("marvel") || low.equals("com-x") || low.equals("com-x.life")) return true;
        if (!inBubble) {
            int words = t.split("\\s+").length;
            if (avgH > medianH * 1.5f && (words <= 3 || t.length() <= 18)) return true;
            boolean allCaps = t.equals(t.toUpperCase(Locale.ROOT)) && t.matches(".*[A-Z].*");
            if (allCaps && words <= 2 && t.length() <= 16) return true;
        }
        return false;
    }

    private static int detectAlign(Group g) {
        if (g.lines.size() < 2) return 1;
        float avgH = g.avgH();
        float leftVar = g.maxLeft - g.minLeft;
        float rightVar = g.maxRight - g.minRight;
        if (leftVar < avgH * 0.35f && rightVar > avgH * 0.55f) return 0;
        if (rightVar < avgH * 0.35f && leftVar > avgH * 0.55f) return 2;
        return 1;
    }

    private static boolean canJoin(Group g, LineData ln) {
        LineData prev = g.lastLine;
        if (prev == null) return false;
        float avgH = g.avgH();
        float minH = Math.min(ln.height(), prev.height());
        float maxH = Math.max(ln.height(), prev.height());
        if (maxH / Math.max(1f, minH) > 1.4f) return false;

        float dy = ln.rect.top - prev.rect.bottom;
        if (dy < -minH * 0.35f || dy > Math.max(avgH * 1.15f, 12f)) return false;

        float ovX = Math.min(ln.rect.right, prev.rect.right) - Math.max(ln.rect.left, prev.rect.left);
        float minW = Math.min(ln.width(), prev.width());
        float maxW = Math.max(ln.width(), prev.width());

        if (dy < -minH * 0.4f && ovX <= 0) return false;

        if (ovX >= minW * 0.45f) {
            if (maxW / Math.max(1f, minW) > 2.2f && ovX < minW * 0.65f) return false;
            return true;
        }

        boolean centered = Math.abs(ln.centerX() - prev.centerX()) <= maxW * 0.36f
                && ovX >= -minW * 0.15f;
        boolean leftAligned = Math.abs(ln.rect.left - g.minLeft) <= avgH * 0.55f && ovX > 0;
        boolean rightAligned = Math.abs(ln.rect.right - g.maxRight) <= avgH * 0.55f && ovX > 0;
        return centered || leftAligned || rightAligned;
    }

    private static String translateText(String raw, Translator tr, Map<String, String> cache) {
        String norm = cleanOcr(raw);
        if (norm.length() < 2 || isPureCyrillic(norm)) return null;
        String protectedText = protectGlossary(norm);
        String cached = cache.get(protectedText);
        if (cached != null) return cached.isEmpty() ? null : cached;

        String g = null, ml = null;
        if (Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(protectedText);
            if (g != null && !isUntranslated(g)) {
                g = restoreGlossary(g);
                cache.put(protectedText, g);
                return g;
            }
        }
        try {
            ml = Tasks.await(tr.translate(protectedText));
        } catch (Exception e) { }
        if (ml != null && !isUntranslated(ml)) {
            ml = restoreGlossary(ml);
            cache.put(protectedText, ml);
            return ml;
        }
        if (!Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(protectedText);
            if (g != null && !isUntranslated(g)) {
                g = restoreGlossary(g);
                cache.put(protectedText, g);
                return g;
            }
        }
        String best = (g != null && g.length() > (ml != null ? ml.length() : 0)) ? g : ml;
        if (best != null) best = restoreGlossary(best);
        cache.put(protectedText, best != null ? best : "");
        return best;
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

        // Увеличиваем копию для точного OCR мелкого шрифта
        float ocrScale = W < 1800 ? 1.6f : 1.0f;
        Bitmap ocrBmp = ocrScale > 1.01f
                ? Bitmap.createScaledBitmap(out, Math.round(W * ocrScale), Math.round(H * ocrScale), true)
                : out;

        List<LineData> rawLines = new ArrayList<>();
        int sliceH = 1500, overlap = 300, step = sliceH - overlap;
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
                    if (clean.length() < 2 || alnum(clean) < 2) continue;
                    float cy = yStart + (lb.top + lb.bottom) / 2f;
                    if (cy < acceptMin || cy >= acceptMax) continue;

                    RectF r = new RectF(
                            lb.left / ocrScale,
                            (lb.top + yStart) / ocrScale,
                            lb.right / ocrScale,
                            (lb.bottom + yStart) / ocrScale
                    );
                    if (r.width() < 7f || r.height() < 8f) continue;
                    clamp(r, W, H);
                    rawLines.add(new LineData(r, clean));
                }
            }
            if (yEnd >= ocrH) break;
        }

        Collections.sort(rawLines, (a, b) -> a.rect.top != b.rect.top
                ? Float.compare(a.rect.top, b.rect.top) : Float.compare(a.rect.left, b.rect.left));

        List<Group> groups = new ArrayList<>();
        for (LineData ln : rawLines) {
            Group target = null;
            for (int i = groups.size() - 1; i >= 0; i--) {
                Group g = groups.get(i);
                if (ln.rect.top - g.rect.bottom > 90f) break;
                if (canJoin(g, ln)) { target = g; break; }
            }
            if (target != null) target.add(ln);
            else { Group g = new Group(); g.add(ln); groups.add(g); }
        }

        List<Float> heights = new ArrayList<>();
        for (Group g : groups) heights.add(g.avgH());
        float medianH = 16f;
        if (!heights.isEmpty()) {
            Collections.sort(heights);
            medianH = heights.get(heights.size() / 2);
        }

        Map<String, String> cache = new HashMap<>();
        List<RectF> allLineRects = new ArrayList<>();
        for (LineData ld : rawLines) allLineRects.add(ld.rect);
        List<RectF> occupied = new ArrayList<>();

        for (Group g : groups) {
            if (g.lines.isEmpty()) continue;
            float avgH = g.avgH();
            if (avgH < 8.5f) continue;

            boolean overlappingPlaced = false;
            for (RectF occ : occupied) {
                if (RectF.intersects(occ, g.rect)) {
                    float ix = Math.min(occ.right, g.rect.right) - Math.max(occ.left, g.rect.left);
                    float iy = Math.min(occ.bottom, g.rect.bottom) - Math.max(occ.top, g.rect.top);
                    if (ix > 0 && iy > 0 && (ix * iy) > g.rect.width() * g.rect.height() * 0.35f) {
                        overlappingPlaced = true;
                        break;
                    }
                }
            }
            if (overlappingPlaced) continue;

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
            if (raw.length() < 2 || isPureCyrillic(raw)) continue;

            ComicDrawer.BgInfo bgInfo = ComicDrawer.analyzeBg(out, g.rect);
            ComicDrawer.BubbleRegion region = null;
            int bg = bgInfo.color;
            if (bgInfo.uniformity >= 0.45f && Models.isLight(bg)) {
                List<RectF> obstacles = new ArrayList<>();
                for (LineData ld : rawLines) {
                    if (ld.rect.top < g.rect.top - 20 || ld.rect.top > g.rect.bottom + 20) {
                        obstacles.add(ld.rect);
                    } else if (!g.lines.contains(ld)) {
                        obstacles.add(ld.rect);
                    }
                }
                region = ComicDrawer.findBubbleInterior(out, g.rect, bg, avgH, obstacles);
            }

            boolean inBubble = region != null && region.found;
            if (isSfxOrLogo(raw, avgH, medianH, inBubble)) continue;

            // Отсекаем верхние кредиты/титулы без пузыря и нижний копирайт
            if (!inBubble) {
                int words = raw.split("\\s+").length;
                String low = raw.toLowerCase(Locale.ROOT);
                if (g.rect.top < H * 0.06f && g.rect.width() > W * 0.4f && avgH < 12f) continue;
                if (g.rect.bottom > H * 0.93f && (low.contains("marvel") || low.contains("www.") || low.contains("rights reserved"))) continue;
                if (words < 3 && raw.length() < 15) continue;
            }

            String translated = translateText(raw, tr, cache);
            if (translated == null || translated.trim().isEmpty()) continue;

            int align = detectAlign(g);
            int fg;
            RectF drawBox;

            if (inBubble) {
                ComicDrawer.erasePixels(out, region.pixels, bg);
                drawBox = new RectF(region.box);
                float mx = Math.max(3f, drawBox.width() * 0.05f);
                float my = Math.max(2f, drawBox.height() * 0.04f);
                drawBox.inset(mx, my);
                clamp(drawBox, W, H);
                fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;
                ComicDrawer.drawComicText(outCanvas(out), drawBox, translated, fg, avgH, align, false, 7.5f);
                occupied.add(new RectF(region.box));
            } else {
                // Открытый фон / нарратив без рамки: аккуратно затираем строки и рисуем на том же месте
                for (LineData ld : g.lines) {
                    RectF tight = new RectF(ld.rect);
                    tight.inset(-1.5f, -1.5f);
                    clamp(tight, W, H);
                    int lbg = ComicDrawer.sampleRingBg(out, tight);
                    ComicDrawer.eraseRect(new Canvas(out), tight, lbg);
                }
                drawBox = new RectF(g.rect);
                float pad = Math.min(5f, avgH * 0.25f);
                drawBox.inset(-pad, -pad);
                clamp(drawBox, W, H);
                int lbg = ComicDrawer.sampleRingBg(out, g.rect);
                fg = Models.isLight(lbg) ? Color.parseColor("#111111") : Color.WHITE;
                ComicDrawer.drawComicText(new Canvas(out), drawBox, translated, fg, avgH, align, true, 7.5f);
                occupied.add(new RectF(drawBox));
            }

            Models.Bubble b = new Models.Bubble();
            b.rect = drawBox;
            b.translatedText = translated;
            b.bgColor = bg;
            b.textColor = fg;
            page.bubbles.add(b);
        }

        page.bitmap = out;
        return page;
    }

    private static Canvas outCanvas(Bitmap bmp) {
        return new Canvas(bmp);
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
                byte[] buf = new byte[8192]; int n;
                while ((n = is.re
