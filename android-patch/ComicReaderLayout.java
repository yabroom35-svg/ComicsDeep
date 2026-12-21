package com.comicreader.app;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.Base64;
import android.view.*;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ComicReaderLayout extends FrameLayout {

    private WebView webView;
    private ScrollView translatedScroll;
    private LinearLayout pagesContainer;
    private TextView statusBar;
    private TextView toggleButton;
    private SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private boolean showingTranslation = false;
    private boolean busy = false;
    private Bitmap lastCapturedBitmap;
    private final List<TranslatedPage> translatedPages = new ArrayList<>();

    static class BubbleInfo {
        RectF rect;
        String translatedText;
        int bgColor;
        int textColor;
    }

    static class TranslatedPage {
        Bitmap bitmap;
        List<BubbleInfo> bubbles = new ArrayList<>();
    }

    public ComicReaderLayout(Context context) {
        super(context);
        prefs = context.getSharedPreferences("comic_prefs", Context.MODE_PRIVATE);
        initUI();
        loadUrl(prefs.getString("last_url", "https://com-x.life"));
    }

    private void initUI() {
        setBackgroundColor(Color.parseColor("#F3F4F6"));

        webView = new WebView(getContext());
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                prefs.edit().putString("last_url", url).apply();
            }
        });
        addView(webView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        translatedScroll = new ScrollView(getContext());
        translatedScroll.setVisibility(GONE);
        translatedScroll.setBackgroundColor(Color.parseColor("#F3F4F6"));
        pagesContainer = new LinearLayout(getContext());
        pagesContainer.setOrientation(LinearLayout.VERTICAL);
        pagesContainer.setPadding(0, 44, 0, 64);
        translatedScroll.addView(pagesContainer);
        addView(translatedScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout topBar = new LinearLayout(getContext());
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(Color.WHITE);
        topBar.setPadding(14, 10, 14, 10);
        topBar.setElevation(4f);

        statusBar = new TextView(getContext());
        statusBar.setText("ComicReader • com-x.life");
        statusBar.setTextColor(Color.parseColor("#1F2937"));
        statusBar.setTextSize(13f);
        statusBar.setSingleLine(true);
        statusBar.setEllipsize(android.text.TextUtils.TruncateAt.END);
        topBar.addView(statusBar, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        toggleButton = new TextView(getContext());
        toggleButton.setText("Показать перевод");
        toggleButton.setTextColor(Color.parseColor("#1D4ED8"));
        toggleButton.setTextSize(12f);
        toggleButton.setPadding(12, 6, 12, 6);
        toggleButton.setVisibility(GONE);
        toggleButton.setOnClickListener(v -> toggleTranslationView());
        topBar.addView(toggleButton);

        LayoutParams topLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        addView(topBar, topLp);

        HorizontalScrollView bottomScroll = new HorizontalScrollView(getContext());
        bottomScroll.setHorizontalScrollBarEnabled(false);
        bottomScroll.setBackgroundColor(Color.WHITE);
        bottomScroll.setElevation(8f);

        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(10, 10, 10, 12);

        bar.addView(makePillButton("Сайт / URL", "#E0F2FE", v -> showUrlDialog()));
        bar.addView(makePillButton("Перевести экран", "#FEF9C3", v -> translateCurrentScreen()));
        bar.addView(makePillButton("Весь комикс", "#DCFCE7", v -> translateWholeComic()));
        bar.addView(makePillButton("Персонаж", "#FEE2E2", v -> startCharacterSelection()));
        bar.addView(makePillButton("Перевод / Сайт", "#EDE9FE", v -> toggleTranslationView()));
        bar.addView(makePillButton("Настройки", "#F3F4F6", v -> showSettingsDialog()));

        bottomScroll.addView(bar);
        LayoutParams bottomLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bottomLp.gravity = Gravity.BOTTOM;
        addView(bottomScroll, bottomLp);
    }

    private TextView makePillButton(String label, String bgHex, OnClickListener listener) {
        TextView btn = new TextView(getContext());
        btn.setText(label);
        btn.setTextColor(Color.parseColor("#111827"));
        btn.setTextSize(13f);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(24, 18, 24, 18);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(40f);
        gd.setStroke(2, Color.parseColor("#E5E7EB"));
        btn.setBackground(gd);
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(8, 0, 8, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    private void loadUrl(String url) {
        statusBar.setText("Загрузка: " + url);
        webView.loadUrl(url);
        prefs.edit().putString("last_url", url).apply();
    }

    private void showUrlDialog() {
        EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(webView.getUrl() != null ? webView.getUrl() : "https://com-x.life");

        new AlertDialog.Builder(getContext())
                .setTitle("Адрес сайта")
                .setView(input)
                .setPositiveButton("Открыть", (d, w) -> {
                    String url = input.getText().toString().trim();
                    if (!url.startsWith("http")) url = "https://" + url;
                    loadUrl(url);
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private Bitmap captureWebView() {
        if (webView.getWidth() == 0 || webView.getHeight() == 0) return null;
        Bitmap bmp = Bitmap.createBitmap(webView.getWidth(), webView.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        webView.draw(canvas);
        return bmp;
    }

    private void translateCurrentScreen() {
        if (busy) {
            Toast.makeText(getContext(), "Подождите, идёт перевод...", Toast.LENGTH_SHORT).show();
            return;
        }
        Bitmap original = captureWebView();
        if (original == null) {
            Toast.makeText(getContext(), "Страница ещё не загружена", Toast.LENGTH_SHORT).show();
            return;
        }
        lastCapturedBitmap = original;
        busy = true;
        statusBar.setText("Распознаю текст и перевожу экран...");

        executor.execute(() -> {
            try {
                TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                Translator translator = createTranslator();
                Tasks.await(translator.downloadModelIfNeeded());

                TranslatedPage page = translateBitmap(original, recognizer, translator);
                mainHandler.post(() -> {
                    busy = false;
                    translatedPages.clear();
                    translatedPages.add(page);
                    renderTranslatedPages();
                    showTranslationView();
                    statusBar.setText("Готово! Двойной тап по облачку — увеличить");
                });
            } catch (Exception e) {
                busy = false;
                mainHandler.post(() -> statusBar.setText("Ошибка перевода: " + e.getMessage()));
            }
        });
    }

    private void translateWholeComic() {
        if (busy) {
            Toast.makeText(getContext(), "Подождите, идёт перевод...", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        statusBar.setText("Ищу все страницы комикса...");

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

        webView.evaluateJavascript(js, value -> {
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
                statusBar.setText("Ошибка поиска картинок: " + e.getMessage());
            }

            if (urls.isEmpty()) {
                busy = false;
                Toast.makeText(getContext(), "Крупных картинок не найдено, перевожу экран", Toast.LENGTH_SHORT).show();
                translateCurrentScreen();
                return;
            }

            final int totalPages = urls.size();
            statusBar.setText("Найдено страниц: " + totalPages + ". Перевод...");

            executor.execute(() -> {
                List<TranslatedPage> results = new ArrayList<>();
                try {
                    TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                    Translator translator = createTranslator();
                    Tasks.await(translator.downloadModelIfNeeded());

                    for (int i = 0; i < totalPages; i++) {
                        final int idx = i + 1;
                        mainHandler.post(() -> statusBar.setText("Перевод комикса: " + idx + " / " + totalPages));
                        Bitmap bmp = downloadBitmap(urls.get(i));
                        if (bmp == null) continue;
                        TranslatedPage tp = translateBitmap(bmp, recognizer, translator);
                        results.add(tp);
                    }

                    mainHandler.post(() -> {
                        busy = false;
                        if (results.isEmpty()) {
                            statusBar.setText("Не удалось скачать страницы комикса");
                            return;
                        }
                        translatedPages.clear();
                        translatedPages.addAll(results);
                        renderTranslatedPages();
                        showTranslationView();
                        statusBar.setText("Весь комикс переведён (" + results.size() + " стр.)");
                    });
                } catch (Exception e) {
                    busy = false;
                    mainHandler.post(() -> statusBar.setText("Ошибка: " + e.getMessage()));
                }
            });
        });
    }

    private Bitmap downloadBitmap(String imageUrl) {
        try {
            URL url = new URL(imageUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", webView.getSettings().getUserAgentString());
            String cookie = CookieManager.getInstance().getCookie(imageUrl);
            if (cookie != null && !cookie.isEmpty()) {
                conn.setRequestProperty("Cookie", cookie);
            }
            String ref = webView.getUrl();
            if (ref != null) {
                conn.setRequestProperty("Referer", ref);
            }
            if (conn.getResponseCode() >= 400) return null;
            InputStream is = conn.getInputStream();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
            byte[] bytes = baos.toByteArray();
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    private Translator createTranslator() {
        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN)
                .build();
        return Translation.getClient(options);
    }

    private TranslatedPage translateBitmap(Bitmap original, TextRecognizer recognizer, Translator translator) throws Exception {
        TranslatedPage page = new TranslatedPage();

        Bitmap workBitmap = original;
        int maxW = 1400;
        if (original.getWidth() > maxW) {
            int nh = Math.max(1, Math.round(original.getHeight() * ((float) maxW / original.getWidth())));
            workBitmap = Bitmap.createScaledBitmap(original, maxW, nh, true);
        }

        Bitmap mutable = workBitmap.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(mutable);

        int sliceH = 1500;
        int overlap = 320;
        int totalH = workBitmap.getHeight();
        int width = workBitmap.getWidth();

        List<BubbleInfo> bubbles = new ArrayList<>();
        int yStart = 0;
        while (yStart < totalH) {
            int yEnd = Math.min(totalH, yStart + sliceH);
            int h = yEnd - yStart;
            if (h < 20) break;

            Bitmap slice = Bitmap.createBitmap(workBitmap, 0, yStart, width, h);
            InputImage inputImage = InputImage.fromBitmap(slice, 0);
            Text text = Tasks.await(recognizer.process(inputImage));

            for (Text.TextBlock block : text.getTextBlocks()) {
                Rect blockBox = block.getBoundingBox();
                if (blockBox == null) continue;

                boolean touchesTop = yStart > 0 && blockBox.top <= 4;
                boolean touchesBottom = yEnd < totalH && blockBox.bottom >= h - 4;
                if (touchesTop || touchesBottom) continue;

                String blockText = block.getText().replace("\n", " ").trim();
                if (blockText.length() < 2) continue;
                if (isMostlyCyrillic(blockText)) continue;

                String translated = Tasks.await(translator.translate(blockText));
                if (translated == null || translated.trim().isEmpty()) continue;

                RectF rect = new RectF(
                        blockBox.left,
                        blockBox.top + yStart,
                        blockBox.right,
                        blockBox.bottom + yStart
                );

                float pad = Math.max(4f, Math.min(12f, rect.height() * 0.08f));
                rect.set(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad);
                rect.left = Math.max(0, rect.left);
                rect.top = Math.max(0, rect.top);
                rect.right = Math.min(mutable.getWidth(), rect.right);
                rect.bottom = Math.min(mutable.getHeight(), rect.bottom);

                int bgColor = estimateDominantColor(mutable, rect);
                int textColor = isLightColor(bgColor) ? Color.parseColor("#111111") : Color.WHITE;

                Paint erasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                erasePaint.setColor(bgColor);
                canvas.drawRoundRect(rect, 10f, 10f, erasePaint);

                drawFittedText(canvas, rect, translated, textColor);

                BubbleInfo bi = new BubbleInfo();
                bi.rect = rect;
                bi.translatedText = translated;
                bi.bgColor = bgColor;
                bi.textColor = textColor;
                bubbles.add(bi);
            }

            if (yEnd >= totalH) break;
            yStart = yEnd - overlap;
        }

        page.bitmap = mutable;
        page.bubbles = bubbles;
        return page;
    }

    private boolean isMostlyCyrillic(String s) {
        int cyr = 0, lat = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'А' && c <= 'я') || c == 'Ё' || c == 'ё') cyr++;
            else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) lat++;
        }
        return cyr > lat;
    }

    private int estimateDominantColor(Bitmap bmp, RectF rect) {
        int left = Math.max(0, (int) rect.left);
        int top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right);
        int bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) return Color.WHITE;

        Map<Integer, Integer> hist = new HashMap<>();
        int stepX = Math.max(1, (right - left) / 28);
        int stepY = Math.max
