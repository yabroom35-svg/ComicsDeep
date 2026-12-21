package com.comicreader.app;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import java.util.*;

public class ComicTextUtils {

    public static String cleanOcr(String s) {
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("(?i)\\bRPOEESSOR\\b|\\bPROEESSOR\\b|\\bPROFESSQR\\b", "PROFESSOR");
        s = s.replaceAll("(?<=\\w)1(?=\\w)", "I");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    public static String postFix(String s) {
        if (s == null) return null;
        String res = s;
        res = res.replaceAll("(?i)\\[*\\s*РОСОМАХ\\w*\\s*\\]*", "Росомаха");
        res = res.replaceAll("(?i)\\[*\\s*ЛЮДИ\\s*ИКС\\s*\\]*", "Люди Икс");
        res = res.replaceAll("(?i)\\[*\\s*НОЧНОЙ\\s*ЗМЕЙ\\s*\\]*", "Ночной Змей");
        res = res.replaceAll("(?i)\\[*\\s*КОЛОСС\\s*\\]*", "Колосс");
        res = res.replaceAll("(?i)\\[*\\s*КИТТИ[^\\]]*\\]*", "Китти Прайд");
        res = res.replaceAll("(?i)\\[*\\s*ШТОРМ\\s*\\]*", "Шторм");
        res = res.replaceAll("(?i)\\[*\\s*РОУГ\\s*\\]*", "Роуг");
        res = res.replaceAll("(?i)\\[*\\s*ПРОФЕССОР[^\\]]*\\]*", "Профессор Ксавьер");
        res = res.replaceAll("(?i)\\[*\\s*ОРOРО\\s*\\]*", "Ороро");
        res = res.replace("Креально близко", "Довольно близко");
        res = res.replace("Огоро", "Ороро");
        res = res.replace("есть чена", "есть шанс");
        res = res.replaceAll("\\[+|\\]+", "");
        res = res.replaceAll("\\s+", " ").trim();
        return res;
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

    public static boolean isSfxOrLogo(String raw, float avgH, float medianH, boolean inBubble) {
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

    public static String translateText(String raw, Translator tr, Map<String, String> cache) {
        String norm = cleanOcr(raw);
        if (norm.length() < 2 || isPureCyrillic(norm)) return null;
        String cached = cache.get(norm);
        if (cached != null) return cached.isEmpty() ? null : cached;

        String g = null, ml = null;
        if (Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(norm);
            if (g != null && !isUntranslated(g)) {
                g = postFix(g);
                cache.put(norm, g);
                return g;
            }
        }
        try { ml = Tasks.await(tr.translate(norm)); } catch (Exception e) { }
        if (ml != null && !isUntranslated(ml)) {
            ml = postFix(ml);
            cache.put(norm, ml);
            return ml;
        }
        if (!Models.ONLINE_TRANSLATE) {
            g = GoogleTranslator.translate(norm);
            if (g != null && !isUntranslated(g)) {
                g = postFix(g);
                cache.put(norm, g);
                return g;
            }
        }
        String best = (g != null && g.length() > (ml != null ? ml.length() : 0)) ? g : ml;
        if (best != null) best = postFix(best);
        cache.put(norm, best != null ? best : "");
        return best;
    }
}
