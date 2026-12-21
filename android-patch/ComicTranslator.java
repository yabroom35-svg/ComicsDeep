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
    public static Translator createTranslator() {
        return Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN).build());
    }

    static class LineData {
        RectF rect; String text;
        LineData(RectF r, String t) { rect = r; text = t; }
        float centerX() { return rect.centerX(); }
    }

    static class Group {
        RectF rect = new RectF(); List<LineData> lines = new ArrayList<>();
        float sumH = 0f, sumW = 0f;
        void add(LineData l) {
            if (lines.isEmpty()) rect.set(l.rect); else rect.union(l.rect);
            lines.add(l); sumH += l.rect.height(); sumW += l.rect.width();
        }
        float avgH() { return lines.isEmpty() ? 20f : sumH / lines.size(); }
        float avgW() { return lines.isEmpty() ? 100f : sumW / lines.size(); }
    }

    private static String normalize(String s) {
        int lat = 0, cyr = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
            else if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
        }
        if (cyr == 0 || lat == 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case 'А': sb.append('A'); break; case 'В': sb.append('B'); break; case 'Е': sb.append('E'); break;
                case 'К': sb.append('K'); break; case 'М': sb.append('M'); break; case 'Н': sb.append('H'); break;
                case 'О': sb.append('O'); break; case 'Р': sb.append('P'); break; case 'С': sb.append('C'); break;
                case 'Т': sb.append('T'); break; case 'У': sb.append('Y'); break; case 'Х': sb.append('X'); break;
                case 'а': sb.append('a'); break; case 'е': sb.append('e'); break; case 'о': sb.append('o'); break;
                case 'р': sb.append('p'); break; case 'с': sb.append('c'); break; case 'у': sb.append('y'); break;
                case 'х': sb.append('x'); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isPureCyrillic(String s) {
        int cyr = 0, lat = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
        }
        return cyr > 0 && lat == 0;
    }

    private static boolean isBad(String s) {
        if (s == null || s.trim().isEmpty()) return true;
        int lat = 0, letters = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
            }
        }
        return letters > 3 && (float) lat / letters > 0.25f;
    }

    private static String myMemory(String text) {
        try {
            URL url = new URL("https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(text, "UTF-8") + "&langpair=en|ru");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000); conn.setReadTimeout(8000);
            if (conn.getResponseCode() >= 400) return null;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = br.readLine()) != null) sb.append(line);
                String resp = sb.toString();
                int idx = resp.indexOf("\"translatedText\":\"");
                if (idx >= 0) {
                    int start = idx + 18, end = resp.indexOf("\"", start);
                    if (end > start) return resp.substring(start, end);
                }
            }
        } catch (Exception e) { }
        return null;
    }

    private static String translateText(String text, Translator tr) {
        String norm = normalize(text);
        String res = null;
        try { res = Tasks.await(tr.translate(norm)); } catch (Exception e) { }
        if (isBad(res)) {
            String alt = myMemory(norm);
            if (alt != null && !isBad(alt)) return alt;
            if (res != null && !res.trim().isEmpty()) return res;
            if (alt != null && !alt.trim().isEmpty()) return alt;
            return norm;
        }
        return res != null ? res : norm;
    }

    private static boolean canJoin(Group g, LineData ln) {
        float gAvgH = g.avgH(), gAvgW = g.avgW();
        float hRatio = ln.rect.height() / Math.max(1f, gAvgH);
        if (hRatio > 2.0f || hRatio < 0.5f) return false;

        float wRatio = Math.max(ln.rect.width(), g.rect.width()) / Math.max(1f, Math.min(ln.rect.width(), g.rect.width()));
        if (wRatio > 2.0f) {
            boolean centeredShort = Math.min(ln.rect.width(), g.rect.width()) < 160f
                    && Math.abs(ln.centerX() - g.rect.centerX()) < Math.max(ln.rect.width(), g.rect.width()) * 0.25f;
            if (!centeredShort) return false;
        }

        float dy = ln.rect.top - g.rect.bottom;
        float maxGap = Math.max(18f, Math.max(ln.rect.height(), gAvgH) * 1.35f);
        if (dy < -ln.rect.height() * 0.45f || dy > maxGap) return false;

        float ovX = Math.min(ln.rect.right, g.rect.right) - Math.max(ln.rect.left, g.rect.left);
        float minW = Math.min(ln.rect.width(), gAvgW);
        float ovY = Math.min(ln.rect.bottom, g.rect.bottom) - Math.max(ln.rect.top, g.rect.top);
        boolean sameRow = ovY > Math.min(ln.rect.height(), gAvgH) * 0.6f;

        if (ovX > minW * 0.25f) return true;
        if (ovX > 0 && !sameRow) return true;

        float gapX = Math.max(ln.rect.left - g.rect.right, g.rect.left - ln.rect.right);
        if (sameRow) return gapX <= Math.max(10f, ln.rect.height() * 0.6f);
        return Math.abs(ln.centerX() - g.rect.centerX()) < Math.max(ln.rect.width(), gAvgW) * 0.35f
                && gapX <= Math.max(24f, ln.rect.height() * 1.4f);
    }

    public static Models.Page translatePage(Bitmap original, TextRecognizer rec, Translator tr) throws Exception {
        Models.Page page = new Models.Page();
        Bitmap work = original;
        if (original.getWidth() > 1400) {
            int nh = Math.max(1, Math.round(original.getHeight() * (1400f / original.getWidth())));
            work = Bitmap.createScaledBitmap(original, 1400, nh, true);
        }
        Bitmap out = work.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(out);
        int totalH = work.getHeight(), width = work.getWidth();
        List<LineData> all = new ArrayList<>();

        int sliceH = 1300, overlap = 300, step = sliceH - overlap;
        for (int yStart = 0; yStart < totalH; yStart += step) {
            int yEnd = Math.min(totalH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 20) break;
            int acceptMin = (yStart == 0) ? 0 : yStart + overlap / 2;
            int acceptMax = (yEnd >= totalH) ? totalH : yEnd - overlap / 2;

            Bitmap slice = Bitmap.createBitmap(work, 0, yStart, width, h);
            Text text = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));
            for (Text.TextBlock block : text.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    Rect lb = line.getBoundingBox();
                    if (lb == null) continue;
                    String lt = line.getText();
                    if (lt == null || lt.trim().length() < 2) continue;
                    float cy = yStart + (lb.top + lb.bottom) / 2f;
                    if (cy < acceptMin || cy >= acceptMax) continue;
                    RectF r = new RectF(lb.left, lb.top + yStart, lb.right, lb.bottom + yStart);
                    if (r.width() < 6f || r.height() < 7f) continue;
                    r.intersect(0, 0, out.getWidth(), out.getHeight());
                    all.add(new LineData(r, lt.trim()));
                }
            }
            if (yEnd >= totalH) break;
        }

        Collections.sort(all, (a, b) -> a.rect.top != b.rect.top
                ? Float.compare(a.rect.top, b.rect.top) : Float.compare(a.rect.left, b.rect.left));

        List<Group> groups = new ArrayList<>();
        for (LineData ln : all) {
            Group target = null;
            for (int i = groups.size() - 1; i >= 0; i--) {
                Group g = groups.get(i);
                if (ln.rect.top - g.rect.bottom > 80f) break;
                if (canJoin(g, ln)) { target = g; break; }
            }
            if (target != null) target.add(ln);
            else { Group g = new Group(); g.add(ln); groups.add(g); }
        }

        for (Group g : groups) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < g.lines.size(); i++) {
                String t = g.lines.get(i).text;
                if (i > 0 && sb.toString().endsWith("-")) {
                    sb.setLength(sb.length() - 1);
                } else if (i > 0) sb.append(" ");
                sb.append(t);
            }
            String raw = sb.toString().replace("\n", " ").trim();
            if (raw.length() < 2 || isPureCyrillic(raw)) continue;
            String translated = translateText(raw, tr);
            if (translated == null || translated.trim().isEmpty()) continue;

            ComicDrawer.BgInfo bgInfo = ComicDrawer.analyzeBg(out, g.rect);
            boolean uniform = bgInfo.uniformity >= 0.55f;
            int bg = bgInfo.color;
            int fg = Models.isLight(bg) ? Color.parseColor("#111111") : Color.WHITE;

            RectF drawRect = new RectF(g.rect);
            float padX = Math.min(8f, g.avgH() * 0.28f), padY = Math.min(6f, g.avgH() * 0.22f);
            drawRect.inset(-padX, -padY);
            drawRect.intersect(0, 0, out.getWidth(), out.getHeight());

            if (uniform) {
                RectF expanded = new RectF(drawRect);
                float extraH = Math.min(g.avgH() * 0.65f, (float) out.getHeight() * 0.08f);
                expanded.inset(0, -extraH);
                expanded.intersect(0, 0, out.getWidth(), out.getHeight());
                ComicDrawer.BgInfo exInfo = ComicDrawer.analyzeBg(out, expanded);
                if (exInfo.uniformity >= 0.55f && Math.abs(exInfo.color - bg) < 30) {
                    drawRect = expanded;
                }
                ComicDrawer.eraseRect(canvas, drawRect, bg);
                ComicDrawer.drawComicText(canvas, drawRect, translated, fg, g.avgH(), true);
            } else {
                for (LineData ld : g.lines) {
                    RectF tight = new RectF(ld.rect);
                    tight.inset(-1.5f, -1.5f);
                    tight.intersect(0, 0, out.getWidth(), out.getHeight());
                    int lbg = ComicDrawer.sampleRingBg(out, tight);
                    ComicDrawer.eraseRect(canvas, tight, lbg);
                }
                ComicDrawer.drawComicText(canvas, drawRect, translated, fg, g.avgH(), false);
            }

            Models.Bubble b = new Models.Bubble();
            b.rect = drawRect; b.translatedText = translated;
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
