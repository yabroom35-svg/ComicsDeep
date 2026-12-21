package com.comicreader.app;

import android.graphics.RectF;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

public class ComicTextUtils {

    private static final String[][] NAMES = {
            {"Professor Charles Xavier", "ZXQ90XZ"},
            {"Charles Xavier", "ZXQ91XZ"},
            {"Professor X", "ZXQ92XZ"},
            {"Kitty Pryde", "ZXQ93XZ"},
            {"Kurt Wagner", "ZXQ94XZ"},
            {"Nightcrawler", "ZXQ95XZ"},
            {"Piotr Rasputin", "ZXQ96XZ"},
            {"Peter Rasputin", "ZXQ97XZ"},
            {"Colossus", "ZXQ98XZ"},
            {"Ororo Munroe", "ZXQ99XZ"},
            {"Ororo", "ZXQ80XZ"},
            {"Storm", "ZXQ81XZ"},
            {"Wolverine", "ZXQ82XZ"},
            {"Logan", "ZXQ83XZ"},
            {"Cyclops", "ZXQ84XZ"},
            {"Jean Grey", "ZXQ85XZ"},
            {"Rogue", "ZXQ86XZ"},
            {"Gambit", "ZXQ87XZ"},
            {"Magneto", "ZXQ88XZ"},
            {"Shi'ar", "ZXQ89XZ"},
            {"Starjammers", "ZXQ70XZ"},
            {"Danger Room", "ZXQ71XZ"},
            {"X-Men", "ZXQ72XZ"},
            {"X-Mansion", "ZXQ73XZ"},
            {"Sentinels", "ZXQ74XZ"},
            {"Sentinel", "ZXQ75XZ"},
            {"Cerebro", "ZXQ76XZ"},
            {"Peter", "ZXQ77XZ"},
            {"Pete", "ZXQ78XZ"},
            {"Kitty", "ZXQ79XZ"}
    };

    private static final Map<String, String> RU = new HashMap<>();
    static {
        RU.put("90", "Профессор Чарльз Ксавьер");
        RU.put("91", "Профессор Чарльз Ксавьер");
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
        RU.put("71", "Комната Опасностей");
        RU.put("72", "Люди Икс");
        RU.put("73", "Особняк Икс");
        RU.put("74", "Стражи");
        RU.put("75", "Страж");
        RU.put("76", "Церебро");
        RU.put("77", "Питер");
        RU.put("78", "Питер");
        RU.put("79", "Китти");
    }

    public static String cleanOcr(String s) {
        if (s == null) return "";
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("(?i)\\bX[- ]?Men\\b", "X-Men");
        s = s.replaceAll("(?<=[A-Za-z])1(?=[A-Za-z])", "I");
        s = s.replaceAll("--+", " — ");
        s = s.replaceAll("^[|~_\\s]+|[|~_\\s]+$", "");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    private static String protect(String s) {
        String res = s;
        for (String[] p : NAMES) {
            res = res.replaceAll("(?i)\\b" + Pattern.quote(p[0]) + "\\b", p[1]);
        }
        return res;
    }

    public static String restoreAndFix(String s) {
        if (s == null) return null;
        String r = s;
        r = r.replaceAll("(?i)ZXQ\\s*(\\d{2})\\s*XZ", "[[$1]]");
        for (int i = 0; i < 10; i++) {
            for (Map.Entry<String, String> e : RU.entrySet()) {
                r = r.replace("[[" + e.getKey() + "]]", e.getValue());
            }
        }
        r = r.replaceAll("(?i)профессор\\s*ксавьер", "Профессор Ксавьер");
        r = r.replaceAll("(?i)профессор\\s*чарльз\\s*ксавьер", "Профессор Чарльз Ксавьер");
        r = r.replaceAll("(?i)(^|\\s)и\\s*росомаха", "$1И Росомаха");
        r = r.replaceAll("([,;:])(?=[А-Яа-яA-Za-z])", "$1 ");
        r = r.replace("Пити", "Питер");
        r = r.replace("Огоро", "Ороро");
        r = r.replace("Креально близко", "Довольно близко");
        r = r.replace("есть чена", "есть шанс");
        r = r.replace("РАЗБОЙНИК", "Роуг");
        r = r.replaceAll("\\[+|\\]+", "");
        r = r.replaceAll("\\s+", " ").trim();
        return r;
    }

    public static boolean isPureCyrillic(String s) {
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

    public static boolean isJunk(String raw, float avgH, float medianH, boolean inBox,
                                 int W, int H, RectF r) {
        String t = raw.trim();
        String low = t.toLowerCase(Locale.ROOT);
        if (low.matches("^(krak|bam|boom|crash|bang|pow|zap|thwip|snikt|whoosh|slam|wham|clang|kaboom|blam|fwoosh|thud|smash|crack|rip|snap|poof|good shot)[!?.]*$")) return true;
        if (low.matches("^(x[- ]?men|xmen|marvel|com[- ]?x(\\.life)?|www\\..*)$")) return true;
        if (low.contains("rights reserved") || low.contains("marvel characters")) return true;
        if (r.top < H * 0.045f && low.matches(".*(writer|penciler|editor|issue|marvel|com-x).*")) return true;
        if (r.bottom > H * 0.93f && (low.contains("marvel") || low.contains("www.") || low.contains("com-x"))) return true;
        if (!inBox) {
            int words = t.split("\\s+").length;
            boolean allCaps = t.equals(t.toUpperCase(Locale.ROOT)) && t.matches(".*[A-Z].*");
            if (allCaps && words <= 2 && t.length() <= 16 && avgH > medianH * 1.3f) return true;
            if (words < 3 && t.length() < 14) return true;
            if (r.width() / Math.max(1f, r.height()) > 12f) return true;
        }
        return false;
    }

    private static String myMemory(String text) {
        try {
            URL u = new URL("https://api.mymemory.translated.net/get?q="
                    + URLEncoder.encode(text, "UTF-8") + "&langpair=en|ru");
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(5000); c.setReadTimeout(6000);
            if (c.getResponseCode() >= 400) return null;
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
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

    public static String translateText(String raw, Translator tr, Map<String, String> cache) {
        String norm = cleanOcr(raw);
        if (norm.length() < 2 || isPureCyrillic(norm)) return null;
        String prot = protect(norm);
        if (cache.containsKey(prot)) return cache.get(prot);

        String g = Models.ONLINE_TRANSLATE ? GoogleTranslator.translate(prot) : null;
        String gr = g != null ? restoreAndFix(g) : null;
        if (gr != null && !isUntranslated(gr)) { cache.put(prot, gr); return gr; }

        String ml = null;
        try { ml = Tasks.await(tr.translate(prot)); } catch (Exception e) { }
        String mr = ml != null ? restoreAndFix(ml) : null;
        if (mr != null && !isUntranslated(mr)) { cache.put(prot, mr); return mr; }

        if (!Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(prot);
            gr = g != null ? restoreAndFix(g) : null;
            if (gr != null && !isUntranslated(gr)) { cache.put(prot, gr); return gr; }
        }
        String mm = myMemory(prot);
        if (mm != null) {
            String mrr = restoreAndFix(mm);
            if (!isUntranslated(mrr)) { cache.put(prot, mrr); return mrr; }
        }
        String best = (gr != null && gr.length() > (mr != null ? mr.length() : 0)) ? gr : mr;
        if (best == null) best = restoreAndFix(prot);
        cache.put(prot, best != null ? best : "");
        return best;
    }
}
