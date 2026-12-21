package com.comicreader.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.*;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.json.JSONArray;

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
    private final List<ComicProcessor.Page> translatedPages = new ArrayList<>();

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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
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
                Translator translator = ComicProcessor.createTranslator();
                Tasks.await(translator.downloadModelIfNeeded());

                ComicProcessor.Page page = ComicProcessor.translateBitmap(original, recognizer, translator);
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
                List<ComicProcessor.Page> results = new ArrayList<>();
                try {
                    TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                    Translator translator = ComicProcessor.createTranslator();
                    Tasks.await(translator.downloadModelIfNeeded());

                    String ua = webView.getSettings().getUserAgentString();
                    String ref = webView.getUrl();

                    for (int i = 0; i < totalPages; i++) {
                        final int idx = i + 1;
                        mainHandler.post(() -> statusBar.setText("Перевод комикса: " + idx + " / " + totalPages));
                        String imgUrl = urls.get(i);
                        String cookie = CookieManager.getInstance().getCookie(imgUrl);
                        Bitmap bmp = ComicProcessor.downloadBitmap(imgUrl, ua, cookie, ref);
                        if (bmp == null) continue;
                        results.add(ComicProcessor.translateBitmap(bmp, recognizer, translator));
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

    private void renderTranslatedPages() {
        pagesContainer.removeAllViews();
        for (ComicProcessor.Page page : translatedPages) {
            PageView pv = new PageView(getContext(), page);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 8, 0, 8);
            pv.setLayoutParams(lp);
            pagesContainer.addView(pv);
        }
    }

    private void showTranslationView() {
        showingTranslation = true;
        webView.setVisibility(GONE);
        translatedScroll.setVisibility(VISIBLE);
        toggleButton.setVisibility(VISIBLE);
        toggleButton.setText("Вернуться на сайт");
    }

    private void toggleTranslationView() {
        if (translatedPages.isEmpty()) {
            Toast.makeText(getContext(), "Сначала нажмите «Перевести экран» или «Весь комикс»", Toast.LENGTH_SHORT).show();
            return;
        }
        showingTranslation = !showingTranslation;
        if (showingTranslation) {
            webView.setVisibility(GONE);
            translatedScroll.setVisibility(VISIBLE);
            toggleButton.setText("Вернуться на сайт");
            statusBar.setText("Режим чтения перевода");
        } else {
            translatedScroll.setVisibility(GONE);
            webView.setVisibility(VISIBLE);
            toggleButton.setText("Показать перевод");
            statusBar.setText("Режим сайта");
        }
    }

    private void startCharacterSelection() {
        Bitmap bmp = (showingTranslation && !translatedPages.isEmpty())
                ? translatedPages.get(0).bitmap
                : captureWebView();
        if (bmp == null) {
            Toast.makeText(getContext(), "Нет изображения для выбора", Toast.LENGTH_SHORT).show();
            return;
        }
        CharacterSelectView selectView = new CharacterSelectView(getContext(), bmp, selectedCrop -> {
            statusBar.setText("Отправляю персонажа в Gemini...");
            requestCharacterSummary(selectedCrop);
        });
        addView(selectView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        statusBar.setText("Проведите пальцем рамку вокруг персонажа");
    }

    private void requestCharacterSummary(Bitmap crop) {
        String apiKey = prefs.getString("gemini_key", "");
        if (apiKey.isEmpty()) {
            mainHandler.post(() -> {
                Toast.makeText(getContext(), "Введите бесплатный Gemini API ключ в настройках", Toast.LENGTH_LONG).show();
                showSettingsDialog();
            });
            return;
        }
        executor.execute(() -> {
            ComicProcessor.requestCharacterSummary(apiKey, crop, (text, isErr) -> {
                mainHandler.post(() -> {
                    statusBar.setText(isErr ? "Ошибка Gemini" : "Сводка по персонажу готова");
                    new AlertDialog.Builder(getContext())
                            .setTitle("Сводка по персонажу")
                            .setMessage(text)
                            .setPositiveButton("Закрыть", null)
                            .show();
                });
            });
        });
    }

    private void showSettingsDialog() {
        LinearLayout layout = new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 16, 32, 16);
        TextView label = new TextView(getContext());
        label.setText("Бесплатный ключ Gemini (aistudio.google.com/app/apikey):");
        layout.addView(label);
        EditText keyInput = new EditText(getContext());
        keyInput.setText(prefs.getString("gemini_key", ""));
        layout.addView(keyInput);
        new AlertDialog.Builder(getContext())
                .setTitle("Настройки")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> prefs.edit().putString("gemini_key", keyInput.getText().toString().trim()).apply())
                .setNegativeButton("Закрыть", null)
                .show();
    }

    private class PageView extends View {
        private final ComicProcessor.Page page;
        private final Matrix matrix = new Matrix();
        private final Matrix invMatrix = new Matrix();
        private long lastTapTime = 0;
        private float lastTapX = 0, lastTapY = 0;

        PageView(Context ctx, ComicProcessor.Page page) {
            super(ctx);
            this.page = page;
            setBackgroundColor(Color.WHITE);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int bmpW = page.bitmap.getWidth();
            int bmpH = page.bitmap.getHeight();
            int h = bmpW > 0 ? (int) ((long) w * bmpH / bmpW) : w;
            setMeasuredDimension(w, Math.max(1, h));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            RectF dst = new RectF(0, 0, getWidth(), getHeight());
            RectF src = new RectF(0, 0, page.bitmap.getWidth(), page.bitmap.getHeight());
            matrix.setRectToRect(src, dst, Matrix.ScaleToFit.FILL);
            matrix.invert(invMatrix);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(page.bitmap, matrix, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                long now = System.currentTimeMillis();
                float x = event.getX(), y = event.getY();
                if (now - lastTapTime < 320 && Math.hypot(x - lastTapX, y - lastTapY) < 90) {
                    lastTapTime = 0;
                    handleDoubleTap(x, y);
                    return true;
                }
                lastTapTime = now;
                lastTapX = x;
                lastTapY = y;
            }
            return true;
        }

        private void handleDoubleTap(float vx, float vy) {
            float[] pts = new float[]{vx, vy};
            invMatrix.mapPoints(pts);
            float bx = pt
