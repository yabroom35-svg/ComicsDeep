package com.comicreader.app;

import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

public class ComicActions {

    public static void translateCurrentScreen(ComicReaderLayout layout) {
        if (layout.busy) {
            Toast.makeText(layout.getContext(), "Подождите, идёт перевод...", Toast.LENGTH_SHORT).show();
            return;
        }
        Bitmap original = layout.captureWebView();
        if (original == null) {
            Toast.makeText(layout.getContext(), "Страница ещё не загружена", Toast.LENGTH_SHORT).show();
            return;
        }
        layout.lastCapturedBitmap = original;
        layout.busy = true;
        layout.statusBar.setText("Распознаю текст и перевожу экран...");

        layout.executor.execute(() -> {
            try {
                TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                Translator translator = ComicProcessor.createTranslator();
                Tasks.await(translator.downloadModelIfNeeded());

                ComicProcessor.Page page = ComicProcessor.translateBitmap(original, recognizer, translator);
                layout.mainHandler.post(() -> {
                    layout.busy = false;
                    layout.translatedPages.clear();
                    layout.translatedPages.add(page);
                    renderTranslatedPages(layout);
                    showTranslationView(layout);
                    layout.statusBar.setText("Готово! Двойной тап по облачку — увеличить");
                });
            } catch (Exception e) {
                layout.busy = false;
                layout.mainHandler.post(() -> layout.statusBar.setText("Ошибка перевода: " + e.getMessage()));
            }
        });
    }

    public static void translateWholeComic(ComicReaderLayout layout) {
        if (layout.busy) {
            Toast.makeText(layout.getContext(), "Подождите, идёт перевод...", Toast.LENGTH_SHORT).show();
            return;
        }
        layout.busy = true;
        layout.statusBar.setText("Ищу все страницы комикса...");

        String js = "(async () => {" +
                "  const total = Math.max(document.body.scrollHeight, document.documentElement.scrollHeight);" +
                "  for (let y = 0; y <= total; y += window.innerHeight * 0.75) {" +
                "    window.scrollTo(0, y);" +
                "    await new Promise(r => setTimeout(r, 220));" +
                "  }" +
                "  window.scrollTo(0, 0);" +
                "  await new Promise(r => setTimeout(r, 150));" +
                "  const imgs = Array.from(document.querySelectorAll('img'));" +
                "  const out = [];" +
                "  const seen = new Set();" +
                "  for (const img of imgs) {" +
                "    const w = img.naturalWidth || img.clientWidth || 0;" +
                "    const h = img.naturalHeight || img.clientHeight || 0;" +
                "    const src = img.currentSrc || img.src || '';" +
                "    if (!src || seen.has(src)) continue;" +
                "    const cls = (img.className || '').toLowerCase();" +
                "    if (cls.includes('avatar') || cls.includes('logo') || cls.includes('icon')) continue;" +
                "    if (w >= 280 && h >= 280) { seen.add(src); out.push(src); }" +
                "  }" +
                "  return JSON.stringify(out);" +
                "})();";

        layout.webView.evaluateJavascript(js, value -> {
            List<String> urls = new ArrayList<>();
            try {
                String unescaped = value;
                if (unescaped != null && unescaped.startsWith("\"") && unescaped.endsWith("\"")) {
                    unescaped = new JSONArray("[" + value + "]").getString(0);
                }
                if (unescaped != null && !unescaped.equals("null")) {
                    JSONArray arr = new JSONArray(unescaped);
                    for (int i = 0; i < arr.length(); i++) {
                        String u = arr.optString(i, "");
                        if (!u.isEmpty()) urls.add(u);
                    }
                }
            } catch (Exception e) {
                layout.statusBar.setText("Ошибка поиска картинок: " + e.getMessage());
            }

            if (urls.isEmpty()) {
                layout.busy = false;
                Toast.makeText(layout.getContext(), "Крупных картинок не найдено, перевожу экран", Toast.LENGTH_SHORT).show();
                translateCurrentScreen(layout);
                return;
            }

            final int totalPages = urls.size();
            layout.statusBar.setText("Найдено страниц: " + totalPages + ". Перевод...");

            layout.executor.execute(() -> {
                List<ComicProcessor.Page> results = new ArrayList<>();
                try {
                    TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                    Translator translator = ComicProcessor.createTranslator();
                    Tasks.await(translator.downloadModelIfNeeded());

                    String ua = layout.webView.getSettings().getUserAgentString();
                    String ref = layout.webView.getUrl();

                    for (int i = 0; i < totalPages; i++) {
                        final int idx = i + 1;
                        layout.mainHandler.post(() -> layout.statusBar.setText("Перевод комикса: " + idx + " / " + totalPages));
                        String imgUrl = urls.get(i);
                        String cookie = CookieManager.getInstance().getCookie(imgUrl);
                        Bitmap bmp = ComicProcessor.downloadBitmap(imgUrl, ua, cookie, ref);
                        if (bmp == null) continue;
                        results.add(ComicProcessor.translateBitmap(bmp, recognizer, translator));
                    }

                    layout.mainHandler.post(() -> {
                        layout.busy = false;
                        if (results.isEmpty()) {
                            layout.statusBar.setText("Не удалось скачать страницы комикса");
                            return;
                        }
                        layout.translatedPages.clear();
                        layout.translatedPages.addAll(results);
                        renderTranslatedPages(layout);
                        showTranslationView(layout);
                        layout.statusBar.setText("Весь комикс переведён (" + results.size() + " стр.)");
                    });
                } catch (Exception e) {
                    layout.busy = false;
                    layout.mainHandler.post(() -> layout.statusBar.setText("Ошибка: " + e.getMessage()));
                }
            });
        });
    }

    public static void renderTranslatedPages(ComicReaderLayout layout) {
        layout.pagesContainer.removeAllViews();
        for (ComicProcessor.Page page : layout.translatedPages) {
            TranslatedPageView pv = new TranslatedPageView(layout.getContext(), page);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 8, 0, 8);
            pv.setLayoutParams(lp);
            layout.pagesContainer.addView(pv);
        }
    }

    public static void showTranslationView(ComicReaderLayout layout) {
        layout.showingTranslation = true;
        layout.webView.setVisibility(View.GONE);
        layout.translatedScroll.setVisibility(View.VISIBLE);
        layout.toggleButton.setVisibility(View.VISIBLE);
        layout.toggleButton.setText("Вернуться на сайт");
    }

    public static void toggleTranslationView(ComicReaderLayout layout) {
        if (layout.translatedPages.isEmpty()) {
            Toast.makeText(layout.getContext(), "Сначала нажмите «Перевести экран» или «Весь комикс»", Toast.LENGTH_SHORT).show();
            return;
        }
        layout.showingTranslation = !layout.showingTranslation;
        if (layout.showingTranslation) {
            layout.webView.setVisibility(View.GONE);
            layout.translatedScroll.setVisibility(View.VISIBLE);
            layout.toggleButton.setText("Вернуться на сайт");
            layout.statusBar.setText("Режим чтения перевода");
        } else {
            layout.translatedScroll.setVisibility(View.GONE);
            layout.webView.setVisibility(View.VISIBLE);
            layout.toggleButton.setText("Показать перевод");
            layout.statusBar.setText("Режим сайта");
        }
    }
}
