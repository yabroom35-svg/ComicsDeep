package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import org.json.JSONArray;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

public class TextUtils {

    private static final String[][] NAMES = {
            {"Professor Charles Xavier", "XQ90Z"},
            {"Charles Xavier", "XQ91Z"},
            {"Professor X", "XQ92Z"},
            {"Kitty Pryde", "XQ93Z"},
            {"Kurt Wagner", "XQ94Z"},
            {"Nightcrawler", "XQ95Z"},
            {"Piotr Rasputin", "XQ96Z"},
            {"Peter Rasputin", "XQ97Z"},
            {"Colossus", "XQ98Z"},
            {"Ororo Munroe", "XQ99Z"},
            {"Ororo", "XQ80Z"},
            {"Storm", "XQ81Z"},
            {"Wolverine", "XQ82Z"},
            {"Logan", "XQ83Z"},
            {"Cyclops", "XQ84Z"},
            {"Jean Grey", "XQ85Z"},
            {"Rogue", "XQ86Z"},
            {"Gambit", "XQ87Z"},
            {"Magneto", "XQ88Z"},
            {"Shi'ar", "XQ89Z"},
            {"Starjammers", "XQ70Z"},
            {"X-Men", "XQ72Z"},
            {"Cerebro", "XQ76Z"}
    };

    private static final Map<String, String> RU = new HashMap<>();
    static {
        RU.put("90", "Профессор Чарльз Ксавьер");
        RU.put("91", "Чарльз Ксавьер");
        RU.put("92", "Профессор Икс");
        RU.put("93", "Китти Прайд");
        RU.put("94", "Курт Вагнер");
        RU.put("95", "Ночной Змей");
        RU.put("96", "Пётр Распутин");
        RU.put("97", "Пётр Распутин");
        RU.put("98", "Колосс");
        RU.put("99", "Ороро Монро");
        RU.put("80", "Ороро");
        RU.put("81", "Шторм");
        RU.put("82", "Росомаха");
        RU.put("83", "Логан");
        RU.put("84", "Циклоп");
        RU.put("85", "Джин Грей");
        RU.put("86", "Роуг");
        RU.put("87", "Гамбит");
        RU.put("88", "Магнето");
        RU.put("89", "Ши'ар");
        RU.put("70", "Старджаммеры");
        RU.put("72", "Люди Икс");
        RU.put("76", "Церебро");
    }

    public static String cleanOcr(String s) {
        if (s == null) return "";
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("--+", " — ");
        s = s.replaceAll("^[|~_\\s]+|[|~_\\s]+$", "");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    private static String protect(String s) {
        String r = s;
        for (String[] p : NAMES) {
            r = r.replaceAll("(?i)\\b" + Pattern.quote(p[0]) + "\\b", p[1]);
        }
        return r;
    }

    public static String restore(String s) {
        if (s == null) return null;
        String r = s;
        r = r.replaceAll("(?i)XQ\\s*(\\d{2})\\s*Z", "[[$1]]");
        for (int k = 0; k < 5; k++) {
            for (Map.Entry<String, String> e : RU.entrySet()) {
                r = r.replace("[[" + e.getKey() + "]]", e.getValue());
            }
        }
        r = r.replace("Огоро", "Ороро");
        r = r.replace("Пити", "Питер");
        r = r.replace("Креально близко", "Довольно близко");
        r = r.replace("есть чена", "есть шанс");
        r = r.replaceAll("\\[+|\\]+", "");
        r = r.replaceAll("\\s+", " ").trim();
        return r;
    }

    public static boolean isCyrillic(String s) {
        int cyr = 0, lat = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
        }
        return cyr >= 2 && lat == 0;
    }

    public static boolean isUntranslated(String s) {
        if (s == null || s.trim().isEmpty()) return true;
        int lat = 0, cyr = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
            else if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
        }
        return lat >= 4 && cyr < Math.max(2, lat * 0.15f);
    }

    public static boolean isJunk(String t, RectF r, int W, int H) {
        String low = t.trim().toLowerCase(Locale.ROOT);
        if (low.matches("^(krak|bam|boom|crash|bang|pow|zap|thwip|snikt|whoosh|slam|wham|clang|kaboom|blam|fwoosh|thud|smash|crack|rip|snap|poof|good shot)[!?.]*$")) return true;
        if (low.matches("^(x[- ]?men|xmen|marvel|com[- ]?x(\\.life)?|www\\..*)$")) return true;
        if (low.contains("rights reserved") || low.contains("marvel characters") || low.contains("pure coincidence")) return true;
        if (low.startsWith("©") || low.contains("copyright")) return true;
        if (r.bottom > H * 0.92f && (low.contains("marvel") || low.contains("www.") || low.contains("com-x"))) return true;
        return false;
    }

    public static int sampleBg(Bitmap bmp, RectF rect) {
        int l = Math.max(0, (int) rect.left), t = Math.max(0, (int) rect.top);
        int r = Math.min(bmp.getWidth() - 1, (int) rect.right), b = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (r <= l || b <= t) return Color.WHITE;
        Map<Integer, int[]> map = new HashMap<>();
        int sx = Math.max(1, (r - l) / 16), sy = Math.max(1, (b - t) / 16);
        for (int x = l; x <= r; x += sx) {
            for (int y = t; y <= b; y += sy) {
                int c = bmp.getPixel(x, y);
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 85) continue;
                int key = ((Color.red(c) >> 4) << 4) << 16 | ((Color.green(c) >> 4) << 4) << 8 | ((Color.blue(c) >> 4) << 4);
                int[] v = map.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; map.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        int[] best = null;
        for (int[] v : map.values()) if (best == null || v[0] > best[0]) best = v;
        return (best == null || best[0] == 0) ? Color.WHITE : Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
    }

    private static String google(String text) {
        try {
            String q = URLEncoder.encode(text, "UTF-8");
            URL u = new URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=ru&dt=t&q=" + q);
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(6000); c.setReadTimeout(7000);
            c.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (c.getResponseCode() >= 400) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String s; while ((s = br.readLine()) != null) sb.append(s);
            }
            JSONArray root = new JSONArray(sb.toString());
            JSONArray segs = root.getJSONArray(0);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < segs.length(); i++) {
                JSONArray seg = segs.getJSONArray(i);
                if (seg.length() > 0 && !seg.isNull(0)) out.append(seg.getString(0));
            }
            return out.toString().trim();
        } catch (Exception e) { return null; }
    }

    private static String myMemory(String text) {
        try {
            URL u = new URL("https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(text, "UTF-8") + "&langpair=en|ru");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(5000); c.setReadTimeout(6000);
            if (c.getResponseCode() >= 400) return null;
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder(); String line;
                while ((line = br.readLine()) != null) sb.append(line);
                String resp = sb.toString();
                int i = resp.indexOf("\"translatedText\":\"");
                if (i >= 0) {
                    int st = i + 18, en = resp.indexOf("\"", st);
                    if (en > st) return resp.substring(st, en);
                }
            }
        } catch (Exception e) { }
        return null;
    }

    public static String translate(String raw, Translator tr, Map<String, String> cache) {
        String norm = cleanOcr(raw);
        if (norm.length() < 2 || isCyrillic(norm)) return null;
        String prot = protect(norm);
        if (cache.containsKey(prot)) return cache.get(prot);

        String g = null, gr = null;

        if (Models.ONLINE_TRANSLATE) {
            g = LibreTranslateHelper.translate(prot);
            if (g != null) gr = restore(g);
            if (gr != null && !isUntranslated(gr)) { cache.put(prot, gr); return gr; }

            g = google(prot);
            if (g != null) gr = restore(g);
            if (gr != null && !isUntranslated(gr)) { cache.put(prot, gr); return gr; }
        }

        String ml = null, mr = null;
        try { ml = Tasks.await(tr.translate(prot)); } catch (Exception e) { }
        if (ml != null) mr = restore(ml);
        if (mr != null && !isUntranslated(mr)) { cache.put(prot, mr); return mr; }

        if (!Models.ONLINE_TRANSLATE) {
            g = LibreTranslateHelper.translate(prot);
            if (g != null) gr = restore(g);
            if (gr != null && !isUntranslated(gr)) { cache.put(prot, gr); return gr; }

            g = google(prot);
            if (g != null) gr = restore(g);
            if (gr != null && !isUntranslated(gr)) { cache.put(prot, gr); return gr; }
        }

        String mm = myMemory(prot);
        if (mm != null) {
            String mrr = restore(mm);
            if (!isUntranslated(mrr)) { cache.put(prot, mrr); return mrr; }
        }

        String best = (gr != null && gr.length() > (mr != null ? mr.length() : 0)) ? gr : mr;
        if (best == null) best = restore(prot);
        cache.put(prot, best != null ? best : "");
        return best;
    }
}
