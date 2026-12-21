package com.comicreader.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.*;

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
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        ((Activity) L.getContext()).startActivityForResult(intent, 1001);
    }

    private static Bitmap decodeUri(ComicReaderLayout L, Uri uri, int maxDim) {
        try {
            byte[] all;
            try (InputStream is = L.getContext().getContentResolver().openInputStream(uri);
                 java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                all = baos.toByteArray();
            }
            return CbzLoader.decodeSampled(all, maxDim);
        } catch (Exception e) { return null; }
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
        L.statusBar.setText("Загрузка моих комиксов...");

        L.executor.execute(() -> {
            try {
                TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                Translator tr = ComicTranslator.createTranslator();
                Tasks.await(tr.downloadModelIfNeeded());

                for (int i = 0; i < uris.size(); i++) {
                    final int idx = i + 1, total = uris.size();
                    Uri uri = uris.get(i);
                    L.mainHandler.post(() -> L.statusBar.setText("Файл " + idx + " / " + total));

                    if (CbzLoader.isZip(L, uri)) {
                        CbzLoader.translateZip(L, uri, rec, tr);
                    } else {
                        Bitmap bmp = decodeUri(L, uri, 2048);
                        if (bmp == null) continue;
                        Models.Page page = ComicTranslator.translatePage(bmp, rec, tr);
                        L.mainHandler.post(() -> L.addPageToReader(page));
                    }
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
        Bitmap bmp = L.captureCurrentView();
        if (bmp == null) {
            Toast.makeText(L.getContext(), "Нет изображения", Toast.LENGTH_SHORT).show();
            return;
        }
        CharacterSelectView sel = new CharacterSelectView(L.getContext(), bmp, crop -> {
            L.statusBar.setText("Запрос сводки по персонажу...");
            L.executor.execute(() -> SummaryProviders.summarize(L, crop, (text, err) ->
                    L.mainHandler.post(() -> {
                        L.statusBar.setText(err ? "Сводка недоступна" : "Сводка готова");
                        new AlertDialog.Builder(L.getContext())
                                .setTitle("Сводка по персонажу")
                                .setMessage(text)
                                .setPositiveButton("Закрыть", null)
                                .show();
                    })
            ));
        });
        L.addView(sel, new FrameLayout.LayoutParams(-1, -1));
        L.statusBar.setText("Обведите персонажа пальцем");
    }

    public static void showSettings(final ComicReaderLayout L) {
        ScrollView scroll = new ScrollView(L.getContext());
        LinearLayout layout = new LinearLayout(L.getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(36, 20, 36, 20);
        scroll.addView(layout);

        CheckBox cbOnline = new CheckBox(L.getContext());
        cbOnline.setText("Онлайн-перевод Google (качественнее)");
        cbOnline.setChecked(L.prefs.getBoolean("translate_online", true));
        layout.addView(cbOnline);

        TextView tProv = new TextView(L.getContext());
        tProv.setText("Сервис сводки по персонажу:");
        tProv.setPadding(0, 16, 0, 4);
        layout.addView(tProv);

        String[] options = {
                "Gemini (Google)",
                "Pollinations (без ключа)",
                "OpenRouter (бесплатный ключ)",
                "Groq (бесплатный ключ)",
                "Офлайн (по тексту облачков)"
        };
        Spinner spinner = new Spinner(L.getContext());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(L.getContext(),
                android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, Math.min(4, L.prefs.getInt("summary_provider", 0))));
        layout.addView(spinner);

        layout.addView(label(L, "Ключ Gemini (aistudio.google.com/app/apikey):"));
        EditText gemini = new EditText(L.getContext());
        gemini.setInputType(InputType.TYPE_CLASS_TEXT);
        gemini.setText(L.prefs.getString("gemini_key", ""));
        layout.addView(gemini);

        layout.addView(label(L, "Ключ OpenRouter (необязательно):"));
        EditText orKey = new EditText(L.getContext());
        orKey.setInputType(InputType.TYPE_CLASS_TEXT);
        orKey.setText(L.prefs.getString("openrouter_key", ""));
        layout.addView(orKey);

        layout.addView(label(L, "Ключ Groq (необязательно):"));
        EditText groq = new EditText(L.getContext());
        groq.setInputType(InputType.TYPE_CLASS_TEXT);
        groq.setText(L.prefs.getString("groq_key", ""));
        layout.addView(groq);

        new AlertDialog.Builder(L.getContext())
                .setTitle("Настройки")
                .setView(scroll)
                .setPositiveButton("Сохранить", (d, w) -> {
                    boolean online = cbOnline.isChecked();
                    Models.ONLINE_TRANSLATE = online;
                    L.prefs.edit()
                            .putBoolean("translate_online", online)
                            .putInt("summary_provider", spinner.getSelectedItemPosition())
                            .putString("gemini_key", gemini.getText().toString().trim())
                            .putString("openrouter_key", orKey.getText().toString().trim())
                            .putString("groq_key", groq.getText().toString().trim())
                            .apply();
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private static TextView label(ComicReaderLayout L, String text) {
        TextView tv = new TextView(L.getContext());
        tv.setText(text);
        tv.setPadding(0, 14, 0, 4);
        return tv;
    }
}
