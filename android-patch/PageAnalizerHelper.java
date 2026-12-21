package com.comicreader.app;

import com.google.mlkit.nl.translate.*;

public class PageAnalyzerHelper {
    public static Translator createTranslator() {
        return Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN).build());
    }
}
