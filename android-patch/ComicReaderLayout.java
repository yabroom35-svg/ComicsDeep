package com.comicreader.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ComicReaderLayout extends FrameLayout {

    WebView webView;
    ScrollView translatedScroll;
    LinearLayout pagesContainer;
    TextView statusBar;
    TextView toggleButton;
    SharedPreferences prefs;
    final Handler mainHandler = new Handler(Looper.getMainLooper());
    final ExecutorService executor = Executors.newSingleThreadExecutor();

    boolean showingTranslation = false;
    boolean busy = false;
    Bitmap lastCapturedBitmap;
    final List<ComicProcessor.Page> translatedPages = new ArrayList<>();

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
        statusBar.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(statusBar, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        toggleButton = new TextView(getContext());
        toggleButton.setText("Показать перевод");
        toggleButton.setTextColor(Color.parseColor("#1D4ED8"));
        toggleButton.setTextSize(12f);
        toggleButton.setPadding(12, 6, 12, 6);
        toggleButton.setVisibility(GONE);
        toggleButton.setOnClickListener(v -> ComicActions.toggleTranslationView(this));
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
        bar.addView(makePillButton("Перевести экран", "#FEF9C3", v -> ComicActions.translateCurrentScreen(this)));
        bar.addView(makePillButton("Весь комикс", "#DCFCE7", v -> ComicActions.translateWholeComic(this)));
        bar.addView(makePillButton("Персонаж", "#FEE2E2", v -> startCharacterSelection()));
        bar.addView(makePillButton("Перевод / Сайт", "#EDE9FE", v -> ComicActions.toggleTranslationView(this)));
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

    Bitmap captureWebView() {
        if (webView.getWidth() == 0 || webView.getHeight() == 0) return null;
        Bitmap bmp = Bitmap.createBitmap(webView.getWidth(), webView.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        webView.draw(canvas);
        return bmp;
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
}
