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

import org.json.JSONArray;
import java.util.*;

public class ComicActions {

    public static void pickComics(ComicReaderLayout L) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        ((Activity) L.getContext()).startActivityForResult(i, 1001);
    }

    public static void loadLocal(ComicReaderLayout L, List<Uri> uris) {
        L.busy = true;
        L.statusBar.setText("Загрузка файлов...");
        L.executor.execute(() -> {
            try {
                for (int i = 0; i < uris.size(); i++) {
                    Uri uri = uris.get(i);
                    final int idx = i + 1, tot = uris.size();
                    L.mainHandler.post(() -> L.statusBar.setText("Файл " + idx + " / " + tot));
                    if (CbzLoader.isZip(L, uri)) {
                        CbzLoader.loadZip(L, uri);
                    } else {
                        Bitmap bmp = CbzLoader.decodeUri(L, uri, 2048);
                        if (bmp == null) continue;
                        Models.Page page = new Models.Page();
                        page.bitmap = bmp;
                        L.mainHandler.post(() -> L.addPageToReader(page));
                    }
                }
                L.busy = false;
                L.mainHandler.post(() -> {
                    L.statusBar.setText("Готово! Идёт анализ текста...");
                    L.analyzePendingPagesAsync();
                });
            } catch (Exception e) {
                L.busy = false;
                L.mainHandler.post(() -> L.statusBar.setText("Ошибка: " + e.getMessage()));
            }
        });
    }

    public static void translateWebScreen(ComicReaderLayout L) {
        Bitmap bmp = L.captureWebView();
        if (bmp == null) return;
        Models.Page page = new Models.Page();
        page.bitmap = bmp;
        L.addPageToReader(page);
        L.analyzePendingPagesAsync();
    }

    public static void translateWholeWeb(ComicReaderLayout L) {
        if (L.busy) return;
        L.busy = true;
        L.statusBar.setText("Поиск страниц комикса...");
        String js = "(async () => {" +
                "  const host = location.hostname, seen = new Set(), out = [];" +
                "  function good(img) {" +
                "    const w = img.naturalWidth || img.width || 0, h = img.naturalHeight || img.height || 0;" +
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
                "      collect(doc); next = doc.querySelector('a[rel=\"next\"], a.next, .nav-next a');" +
                "    } catch (e) { break; }" +
                "  }" +
                "  return JSON.stringify(out);" +
                "})();";

        L.webView.evaluateJavascript(js, value -> {
            List<String> urls = new ArrayList<>();
            try {
                String s = value;
                if (s != null && s.startsWith("\"") && s.endsWith("\"")) s = new JSONArray("[" + value + "]").getString(0);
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
                translateWebScreen(L);
                return;
            }
            final int total = urls.size();
            L.statusBar.setText("Загрузка " + total + " стр...");
            L.executor.execute(() -> {
                String ua = L.webView.getSettings().getUserAgentString();
                String ref = L.webView.getUrl();
                for (int i = 0; i < total; i++) {
                    final int cur = i + 1;
                    L.mainHandler.post(() -> L.statusBar.setText("Загрузка " + cur + " / " + total));
                    String imgUrl = urls.get(i);
                    String cookie = CookieManager.getInstance().getCookie(imgUrl);
                    Bitmap bmp = downloadBitmap(imgUrl, ua, cookie, ref);
                    if (bmp == null) continue;
                    Models.Page page = new Models.Page();
                    page.bitmap = bmp;
                    L.mainHandler.post(() -> L.addPageToReader(page));
                }
                L.busy = false;
                L.mainHandler.post(() -> {
                    L.statusBar.setText("Загружено. Идёт анализ текста...");
                    L.analyzePendingPagesAsync();
                });
            });
        });
    }

    private static Bitmap downloadBitmap(String urlStr, String ua, String cookie, String ref) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(urlStr).openConnection();
            c.setConnectTimeout(15000); c.setReadTimeout(20000);
            if (ua != null) c.setRequestProperty("User-Agent", ua);
            if (cookie != null && !cookie.isEmpty()) c.setRequestProperty("Cookie", cookie);
            if (ref != null) c.setRequestProperty("Referer", ref);
            if (c.getResponseCode() >= 400) return null;
            try (java.io.InputStream is = c.getInputStream(); java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream()) {
                byte[] buf = new byte[8192]; int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                byte[] data = baos.toByteArray();
                return android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
            }
        } catch (Exception e) { return null; }
    }

    public static void startCharacterPick(final ComicReaderLayout L) {
        Bitmap bmp = L.getCurrentBitmap();
        if (bmp == null) {
            Toast.makeText(L.getContext(), "Нет изображения", Toast.LENGTH_SHORT).show();
            return;
        }
        CharacterSelectView sel = new CharacterSelectView(L.getContext(), bmp, crop -> {
            L.statusBar.setText("Запрос сводки по персонажу...");
            L.executor.execute(() -> SummaryProviders.summarize(L, crop, (text, err) ->
                    L.mainHandler.post(() -> new AlertDialog.Builder(L.getContext())
                            .setTitle("Сводка по персонажу")
                            .setMessage(text)
                            .setPositiveButton("Закрыть", null)
                            .show())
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

        layout.addView(label(L, "Переводчик комиксов:"));
        String[] trOpts = {
                "Gemini (ИИ, контекст) — нужен ключ",
                "Pollinations AI (ИИ, без ключа)",
                "Google Translate (онлайн)",
                "LibreTranslate (онлайн)",
                "OpenRouter (ИИ, ключ)",
                "Groq (ИИ, ключ)",
                "ML Kit (офлайн)"
        };
        Spinner trSp = new Spinner(L.getContext());
        ArrayAdapter<String> trAd = new ArrayAdapter<>(L.getContext(), android.R.layout.simple_spinner_item, trOpts);
        trAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        trSp.setAdapter(trAd);
        trSp.setSelection(Math.max(0, Math.min(6, L.prefs.getInt("translate_provider", 0))));
        layout.addView(trSp);

        layout.addView(label(L, "Сервис сводки по персонажу:"));
        String[] sumOpts = {"Gemini (Google)", "Pollinations (без ключа)", "OpenRouter", "Groq", "Офлайн"};
        Spinner sumSp = new Spinner(L.getContext());
        ArrayAdapter<String> sumAd = new ArrayAdapter<>(L.getContext(), android.R.layout.simple_spinner_item, sumOpts);
        sumAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sumSp.setAdapter(sumAd);
        sumSp.setSelection(Math.max(0, Math.min(4, L.prefs.getInt("summary_provider", 0))));
        layout.addView(sumSp);

        layout.addView(label(L, "Ключ Gemini (aistudio.google.com/app/apikey):"));
        EditText gem = new EditText(L.getContext());
        gem.setInputType(InputType.TYPE_CLASS_TEXT);
        gem.setText(L.prefs.getString("gemini_key", ""));
        layout.addView(gem);

        layout.addView(label(L, "Ключ OpenRouter (необязательно):"));
        EditText or = new EditText(L.getContext());
        or.setInputType(InputType.TYPE_CLASS_TEXT);
        or.setText(L.prefs.getString("openrouter_key", ""));
        layout.addView(or);

        layout.addView(label(L, "Ключ Groq (необязательно):"));
        EditText gr = new EditText(L.getContext());
        gr.setInputType(InputType.TYPE_CLASS_TEXT);
        gr.setText(L.prefs.getString("groq_key", ""));
        layout.addView(gr);

        new AlertDialog.Builder(L.getContext())
                .setTitle("Настройки")
                .setView(scroll)
                .setPositiveButton("Сохранить", (d, w) -> {
                    L.prefs.edit()
                            .putInt("translate_provider", trSp.getSelectedItemPosition())
                            .putInt("summary_provider", sumSp.getSelectedItemPosition())
                            .putString("gemini_key", gem.getText().toString().trim())
                            .putString("openrouter_key", or.getText().toString().trim())
                            .putString("groq_key", gr.getText().toString().trim())
                            .apply();
                    Models.loadPrefs(L.prefs);
                    Toast.makeText(L.getContext(), "Сохранено", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private static TextView label(ComicReaderLayout L, String s) {
        TextView tv = new TextView(L.getContext());
        tv.setText(s);
        tv.setPadding(0, 12, 0, 4);
        return tv;
    }
}
