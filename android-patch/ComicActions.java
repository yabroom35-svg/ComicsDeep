package com.comicreader.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import java.io.InputStream;
import java.util.*;

public class ComicActions {

    public static void pickComics(ComicReaderLayout L) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        ((Activity) L.getContext()).startActivityForResult(intent, 1001);
    }

    public static void translateLocal(ComicReaderLayout L, List<Uri> uris) {
        L.homeContainer.setVisibility(View.GONE);
        L.webView.setVisibility(View.GONE);
        L.readerOverlay.setVisibility(View.VISIBLE);
        L.bottomBar.setVisibility(View.VISIBLE);
        L.toggleButton.setVisibility(View.GONE);
        L.busy = true;
        L.showingTranslation = true;
        L.translatedPages.clear();
        L.pagesContainer.removeAllViews();
        L.statusBar.setText("Перевод моих комиксов...");

        L.executor.execute(() -> {
            try {
                TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                Translator tr = ComicTranslator.createTranslator();
                Tasks.await(tr.downloadModelIfNeeded());

                for (int i = 0; i < uris.size(); i++) {
                    final int idx = i + 1, total = uris.size();
                    L.mainHandler.post(() -> L.statusBar.setText("Мой комикс: " + idx + " / " + total));
                    Bitmap bmp = decodeUri(L, uris.get(i), 1600);
                    if (bmp == null) continue;
                    Models.Page page = ComicTranslator.translatePage(bmp, rec, tr);
                    L.mainHandler.post(() -> L.addPageToReader(page));
                }
                L.mainHandler.post(() -> {
                    L.busy = false;
                    L.statusBar.setText("Готово! Масштаб пальцами, двойной тап по облачку");
                });
            } catch (Exception e) {
                L.busy = false;
                L.mainHandler.post(() -> L.statusBar.setText("Ошибка: " + e.getMessage()));
            }
        });
    }

    private static Bitmap decodeUri(ComicReaderLayout L, Uri uri, int maxDim) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream is = L.getContext().getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(is, null, o);
            }
            int sample = 1;
            while (o.outWidth / sample > maxDim || o.outHeight / sample > maxDim) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            try (InputStream is = L.getContext().getContentResolver().openInputStream(uri)) {
                return BitmapFactory.decodeStream(is, null, o2);
            }
        } catch (Exception e) { return null; }
    }

    public static void translateScreen(ComicReaderLayout L) {
        if (L.busy) { Toast.makeText(L.getContext(), "Подождите...", Toast.LENGTH_SHORT).show(); return; }
        Bitmap bmp = L.captureWebView();
        if (bmp == null) return;
        L.lastCapturedBitmap = bmp;
        L.busy = true;
        L.statusBar.setText("Перевод экрана...");
        L.executor.execute(() -> {
            try {
                TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                Translator tr = ComicTranslator.createTranslator();
                Tasks.await(tr.downloadModelIfNeeded());
                Models.Page page = ComicTranslator.translatePage(bmp, rec, tr);
                L.mainHandler.post(() -> {
                    L.busy = false;
                    L.translatedPages.clear();
                    L.pagesContainer.removeAllViews();
                    L.addPageToReader(page);
                    L.statusBar.setText("Готово!");
                });
            } catch (Exception e) {
                L.busy = false;
                L.mainHandler.post(() -> L.statusBar.setText("Ошибка: " + e.getMessage()));
            }
        });
    }

    public static void translateWholeComic(ComicReaderLayout L) {
        if (L.busy) { Toast.makeText(L.getContext(), "Подождите, идёт перевод...", Toast.LENGTH_SHORT).show(); return; }
        L.busy = true;
        L.statusBar.setText("Поиск страниц комикса...");

        String js = "(async () => {" +
                "  const host = location.hostname;" +
                "  const seen = new Set(), out = [];" +
                "  function good(img) {" +
                "    const w = img.naturalWidth || img.width || 0;" +
                "    const h = img.naturalHeight || img.height || 0;" +
                "    const src = img.currentSrc || img.src || '';" +
                "    if (!src || !src.startsWith('http')) return null;" +
                "    const cls = (img.className || '').toLowerCase();" +
                "    if (cls.includes('avatar') || cls.includes('logo') || cls.includes('icon')) return null;" +
                "    return (w >= 250 && h >= 250) ? src : null;" +
                "  }" +
                "  function collect(doc) {" +
                "    for (const img of doc.querySelectorAll('img')) {" +
                "      const u = good(img); if (u && !seen.has(u)) { seen.add(u); out.push(u); }" +
                "    }" +
                "  }" +
                "  const total = Math.max(document.body.scrollHeight, document.documentElement.scrollHeight);" +
                "  for (let y = 0; y <= total; y += window.innerHeight * 0.75) {" +
                "    window.scrollTo(0, y); await new Promise(r => setTimeout(r, 160));" +
                "  }" +
                "  window.scrollTo(0, 0); await new Promise(r => setTimeout(r, 100));" +
                "  collect(document);" +
                "  let next = document.querySelector('a[rel=\"next\"], a.next, .nav-next a, .pagination a.next');" +
                "  let steps = 0;" +
                "  while (next && steps < 4) {" +
                "    const href = next.href; if (!href || !href.includes(host)) break;" +
                "    next = null; steps++;" +
                "    try {" +
                "      const resp = await fetch(href, { credentials: 'include' });" +
                "      const doc = new DOMParser().parseFromString(await resp.text(), 'text/html');" +
                "      collect(doc);" +
                "      next = doc.querySelector('a[rel=\"next\"], a.next, .nav-next a');" +
                "    } catch (e) { break; }" +
                "  }" +
                "  return JSON.stringify(out);" +
                "})();";

        L.webView.evaluateJavascript(js, value -> {
            List<String> urls = new ArrayList<>();
            try {
                String s = value;
                if (s != null && s.startsWith("\"") && s.endsWith("\"")) {
                    s = new JSONArray("[" + value + "]").getString(0);
                }
                if (s != null && !s.equals("null")) {
                    JSONArray arr = new JSONArray(s);
                    for (int i = 0; i < arr.length(); i++) {
                        String u = arr.optString(i, "");
                        if (!u.isEmpty()) urls.add(u);
                    }
                }
            } catch (Exception e) { }

            if (urls.isEmpty()) {
                L.busy = false;
                Toast.makeText(L.getContext(), "Картинок не найдено, перевожу экран", Toast.LENGTH_SHORT).show();
                translateScreen(L);
                return;
            }

            final int total = urls.size();
            L.statusBar.setText("Найдено " + total + " стр. Фоновый перевод...");

            L.executor.execute(() -> {
                try {
                    TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                    Translator tr = ComicTranslator.createTranslator();
                    Tasks.await(tr.downloadModelIfNeeded());
                    String ua = L.webView.getSettings().getUserAgentString();
                    String ref = L.webView.getUrl();

                    L.mainHandler.post(() -> {
                        L.translatedPages.clear();
                        L.pagesContainer.removeAllViews();
                    });

                    for (int i = 0; i < total; i++) {
                        final int idx = i + 1;
                        L.mainHandler.post(() -> L.statusBar.setText("Перевод страницы " + idx + " / " + total));
                        String imgUrl = urls.get(i);
                        String cookie = CookieManager.getInstance().getCookie(imgUrl);
                        Bitmap bmp = ComicTranslator.downloadBitmap(imgUrl, ua, cookie, ref);
                        if (bmp == null) continue;
                        Models.Page page = ComicTranslator.translatePage(bmp, rec, tr);
                        L.mainHandler.post(() -> L.addPageToReader(page));
                    }
                    L.mainHandler.post(() -> {
                        L.busy = false;
                        L.statusBar.setText("Готово: " + L.translatedPages.size() + " стр.");
                    });
                } catch (Exception e) {
                    L.busy = false;
                    L.mainHandler.post(() -> L.statusBar.setText("Ошибка: " + e.getMessage()));
                }
            });
        });
    }

    public static void startCharacterPick(final ComicReaderLayout L) {
        Bitmap bmp = (L.showingTranslation && !L.translatedPages.isEmpty())
                ? L.translatedPages.get(0).bitmap
                : L.captureWebView();
        if (bmp == null) { Toast.makeText(L.getContext(), "Нет изображения", Toast.LENGTH_SHORT).show(); return; }
        CharacterSelectView sel = new CharacterSelectView(L.getContext(), bmp, crop -> {
            L.statusBar.setText("Запрос сводки в Gemini...");
            summarize(L, crop);
        });
        L.addView(sel, new FrameLayout.LayoutParams(-1, -1));
        L.statusBar.setText("Обведите персонажа пальцем");
    }

    private static void summarize(final ComicReaderLayout L, Bitmap crop) {
        String key = L.prefs.getString("gemini_key", "");
        if (key.isEmpty()) {
            Toast.makeText(L.getContext(), "Введите бесплатный ключ Gemini в настройках", Toast.LENGTH_LONG).show();
            showSettings(L);
            return;
        }
        L.executor.execute(() -> ComicTranslator.summarize(key, crop, (text, err) ->
                L.mainHandler.post(() -> {
                    L.statusBar.setText(err ? "Ошибка Gemini" : "Сводка готова");
                    new AlertDialog.Builder(L.getContext())
                            .setTitle("Сводка по персонажу")
                            .setMessage(text)
                            .setPositiveButton("Закрыть", null)
                            .show();
                })
        ));
    }

    public static void showSettings(final ComicReaderLayout L) {
        LinearLayout layout = new LinearLayout(L.getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 16, 32, 16);
        TextView label = new TextView(L.getContext());
        label.setText("Бесплатный ключ Gemini (aistudio.google.com/app/apikey):");
        layout.addView(label);
        EditText input = new EditText(L.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(L.prefs.getString("gemini_key", ""));
        layout.addView(input);
        new AlertDialog.Builder(L.getContext())
                .setTitle("Настройки")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> L.prefs.edit().putString("gemini_key", input.getText().toString().trim()).apply())
                .setNegativeButton("Закрыть", null)
                .show();
    }
}
