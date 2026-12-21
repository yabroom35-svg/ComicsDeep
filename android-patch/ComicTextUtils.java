package com.comicreader.app;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

public class ComicTextUtils {

    public static String cleanOcr(String s) {
        if (s == null) return "";
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("(?i)\\bX[- ]?Men\\b", "X-Men");
        s = s.replaceAll("(?i)\\bRPOEESSOR\\b|\\bPROEESSOR\\b|\\bPROFESSQR\\b", "PROFESSOR");
        s = s.replaceAll("(?i)\\bNIGHTCRAWLER\\b", "Nightcrawler");
        s = s.replaceAll("(?<=[A-Za-z])1(?=[A-Za-z])", "I");
        s = s.replaceAll("--+", " — ");
        s = s.replaceAll("^[|~_\\s]+|[|~_\\s]+$", "");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    public static String postFix(String s) {
        if (s == null) return null;
        String r = s;
        r = r.replaceAll("(?i)\\[*\\s*РОСОМАХ\\w*\\s*\\]*", "Росомаха");
        r = r.replaceAll("(?i)\\[*\\s*ЛЮДИ\\s*ИКС\\s*\\]*", "Люди Икс");
        r = r.replaceAll("(?i)\\[*\\s*НОЧНОЙ\\s*ЗМЕЙ\\s*\\]*", "Ночной Змей");
        r = r.replaceAll("(?i)\\[*\\s*КОЛОСС\\s*\\]*", "Колосс");
        r = r.replaceAll("(?i)\\[*\\s*КИТТИ[^\\]]*\\]*", "Китти Прайд");
        r = r.replaceAll("(?i)\\[*\\s*ШТОРМ\\s*\\]*", "Шторм");
        r = r.replaceAll("(?i)\\[*\\s*РОУГ\\s*\\]*", "Роуг");
        r = r.replaceAll("(?i)\\[*\\s*ПРОФЕССОР[^\\]]*\\]*", "Профессор Ксавьер");
        r = r.replaceAll("(?i)\\[*\\s*ОР[О0]РО\\s*\\]*", "Ороро");
        r = r.replaceAll("(?i)\\[*\\s*КСАВЬЕР\\s*\\]*", "Ксавьер");
        r = r.replace("Креально близко", "Довольно близко");
        r = r.replace("Огоро", "Ороро");
        r = r.replace("есть чена", "есть шанс");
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

    public static boolean isJunk(String raw, float avgH, float medianH, boolean inBox, int W, int H, android.graphics.RectF r) {
        String t = raw.trim();
        String low = t.toLowerCase(Locale.ROOT);
        if (low.matches("^(krak|bam|boom|crash|bang|pow|zap|thwip|snikt|whoosh|slam|wham|clang|kaboom|blam|fwoosh|thud|smash|crack|rip|snap|poof|good shot)[!?.]*$")) return true;
        if (low.matches("^(x[- ]?men|xmen|marvel|com[- ]?x(\\.life)?|www\\..*)$")) return true;
        if (low.contains("rights reserved") || low.contains("marvel characters") || low.contains("чисто случайным")) return true;
        if (r.top < H * 0.04f && low.matches(".*(writer|penciler|editor|issue|marvel|com-x).*")) return true;
        if (r.bottom > H * 0.94f && (low.contains("marvel") || low.contains("www.") || low.contains("com-x") || avgH < 9f)) return true;
        if (!inBox) {
            int words = t.split("\\s+").length;
            boolean allCaps = t.equals(t.toUpperCase(Locale.ROOT)) && t.matches(".*[A-Z].*");
            if (allCaps && words <= 2 && t.length() <= 16 && avgH > medianH * 1.3f) return true;
            if (words < 3 && t.length() < 14) return true;
        }
        return false;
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

    public static String translateText(String raw, Translator tr, Map<String, String> cache) {
        String norm = cleanOcr(raw);
        if (norm.length() < 2 || isPureCyrillic(norm)) return null;
        if (cache.containsKey(norm)) return cache.get(norm);

        String g = Models.ONLINE_TRANSLATE ? GoogleTranslator.translate(norm) : null;
        if (g != null && !isUntranslated(g)) { g = postFix(g); cache.put(norm, g); return g; }

        String ml = null;
        try { ml = Tasks.await(tr.translate(norm)); } catch (Exception e) { }
        if (ml != null && !isUntranslated(ml)) { ml = postFix(ml); cache.put(norm, ml); return ml; }

        if (g == null) {
            g = GoogleTranslator.translate(norm);
            if (g != null && !isUntranslated(g)) { g = postFix(g); cache.put(norm, g); return g; }
        }
        String mm = myMemory(norm);
        if (mm != null && !isUntranslated(mm)) { mm = postFix(mm); cache.put(norm, mm); return mm; }

        String best = (g != null && g.length() > (ml != null ? ml.length() : 0)) ? g : ml;
        if (best != null) best = postFix(best);
        cache.put(norm, best != null ? best : "");
        return best;
    }
}
