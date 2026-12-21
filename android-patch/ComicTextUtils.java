package com.comicreader.app;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import java.util.*;
import java.util.regex.Pattern;

public class ComicTextUtils {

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

    public static String cleanOcr(String s) {
        s = s.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("(?i)\\bRPOEESSOR\\b|\\bPROEESSOR\\b|\\bPROFESSQR\\b", "PROFESSOR");
        s = s.replaceAll("(?<=\\w)1(?=\\w)", "I");
        s = s.replaceAll("\\s+([,.!?;:])", "$1");
        return s.trim();
    }

    public static String protectGlossary(String s) {
        String res = s;
        for (String[] pair : GLOSSARY) {
            res = res.replaceAll("(?i)\\b" + Pattern.quote(pair[0]) + "\\b", pair[1]);
        }
        return res;
    }

    public static String restoreGlossary(String s) {
        String res = s;
        for (Map.Entry<String, String> e : GLOSSARY_RU.entrySet()) {
            res = res.replace(e.getKey(), e.getValue());
        }
        res = res.replace("Креально близко", "Довольно близко");
        res = res.replace("Огоро", "Ороро");
        res = res.replace("есть чена", "есть шанс");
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
        try { ml = Tasks.await(tr.translate(protectedText)); } catch (Exception e) { }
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
}
