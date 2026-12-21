package com.comicreader.app;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ComicReaderLayout extends FrameLayout {

    WebView webView;
    ScrollView translatedScroll;
    LinearLayout pagesContainer;
    LinearLayout homeContainer;
    FrameLayout readerOverlay;
    TextView statusBar;
    TextView toggleButton;
    HorizontalScrollView bottomBar;
    SharedPreferences prefs;

    final Handler mainHandler = new Handler(Looper.getMainLooper());
    final ExecutorService executor = Executors.newSingleThreadExecutor();
    boolean showingTranslation = false;
    boolean busy = false;
    Bitmap lastCapturedBitmap;
    final List<Models.Page> translatedPages = new ArrayList<>();

    public ComicReaderLayout(Context context) {
        super(context);
        Models.initFont(context);
        prefs = context.getSharedPreferences("comic_prefs", Context.MODE_PRIVATE);
        buildUi();
        showHome();
    }

    private void buildUi() {
        setBackgroundColor(Color.parseColor("#121218"));

        webView = new WebView(getContext());
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                prefs.edit().putString("last_url", url).apply();
            }
        });
        webView.setVisibility(GONE);
        addView(webView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        readerOverlay = new FrameLayout(getContext());
        readerOverlay.setBackgroundColor(Color.parseColor("#121218"));
        readerOverlay.setVisibility(GONE);

        translatedScroll = new ScrollView(getContext());
        translatedScroll.setBackgroundColor(Color.parseColor("#121218"));
        pagesContainer = new LinearLayout(getContext());
        pagesContainer.setOrientation(LinearLayout.VERTICAL);
        pagesContainer.setPadding(0, 44, 0, 80);
        translatedScroll.addView(pagesContainer);
        readerOverlay.addView(translatedScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(readerOverlay, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        homeContainer = new LinearLayout(getContext());
        homeContainer.setOrientation(LinearLayout.VERTICAL);
        homeContainer.setBackgroundColor(Color.parseColor("#121218"));
        homeContainer.setPadding(24, 80, 24, 24);
        homeContainer.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView title = new TextView(getContext());
        title.setText("COMIC READER");
        title.setTextColor(Color.parseColor("#FFD700"));
        title.setTextSize(34f);
        title.setTypeface(Models.comicFont());
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 10, 0, 30);
        homeContainer.addView(title);

        homeContainer.addView(bigButton("Мои комиксы / CBZ\n(перевести файлы)", "#B3E94560", v -> ComicActions.pickComics(this)));
        homeContainer.addView(bigButton("Com-X.life", "#B300D4FF", v -> openComX()));
        homeContainer.addView(bigButton("Настройки", "#B3FFD700", v -> ComicActions.showSettings(this)));
        addView(homeContainer, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setBackgroundColor(Color.parseColor("#66000000"));
        top.setPadding(12, 8, 12, 8);

        statusBar = new TextView(getContext());
        statusBar.setText("ComicReader");
        statusBar.setTextColor(Color.WHITE);
        statusBar.setTextSize(13f);
        statusBar.setSingleLine(true);
        statusBar.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(statusBar, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        toggleButton = new TextView(getContext());
        toggleButton.setText("Перевод");
        toggleButton.setTextColor(Color.parseColor("#FFD700"));
        toggleButton.setTextSize(12f);
        toggleButton.setTypeface(Models.comicFont());
        toggleButton.setPadding(12, 6, 12, 6);
        toggleButton.setVisibility(GONE);
        toggleButton.setOnClickListener(v -> toggleTranslation());
        top.addView(toggleButton);

        LayoutParams topLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        addView(top, topLp);

        bottomBar = new HorizontalScrollView(getContext());
        bottomBar.setHorizontalScrollBarEnabled(false);
        bottomBar.setBackgroundColor(Color.parseColor("#66000000"));
        bottomBar.setVisibility(GONE);

        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(10, 8, 10, 10);
        bar.addView(pill("Меню", "#AA222222", v -> showHome()));
        bar.addView(pill("Весь комикс", "#AAE94560", v -> ComicActions.translateWholeComic(this)));
        bar.addView(pill("Экран", "#AA00D4FF", v -> ComicActions.translateScreen(this)));
        bar.addView(pill("Персонаж", "#AAFFD700", v -> ComicActions.startCharacterPick(this)));
        bar.addView(pill("Настройки", "#AA555555", v -> ComicActions.showSettings(this)));

        bottomBar.addView(bar);
        LayoutParams botLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        botLp.gravity = Gravity.BOTTOM;
        addView(bottomBar, botLp);
    }

    private TextView bigButton(String label, String color, OnClickListener l) {
        TextView btn = new TextView(getContext());
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(20f);
        btn.setTypeface(Models.comicFont());
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(24, 28, 24, 28);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(color));
        gd.setCornerRadius(24f);
        gd.setStroke(4, Color.WHITE);
        btn.setBackground(gd);
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 12, 0, 12);
        btn.setLayoutParams(lp);
        return btn;
    }

    private TextView pill(String label, String color, OnClickListener l) {
        TextView btn = new TextView(getContext());
        btn.setText(label);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(13f);
        btn.setTypeface(Models.comicFont());
        btn.setPadding(20, 12, 20, 12);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(color));
        gd.setCornerRadius(36f);
        gd.setStroke(2, Color.WHITE);
        btn.setBackground(gd);
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(6, 0, 6, 0);
        btn.setLayoutParams(lp);
        return btn;
    }

    void showHome() {
        homeContainer.setVisibility(VISIBLE);
        webView.setVisibility(GONE);
        readerOverlay.setVisibility(GONE);
        bottomBar.setVisibility(GONE);
        toggleButton.setVisibility(GONE);
        statusBar.setText("ComicReader");
    }

    private void openComX() {
        homeContainer.setVisibility(GONE);
        readerOverlay.setVisibility(GONE);
        webView.setVisibility(VISIBLE);
        bottomBar.setVisibility(VISIBLE);
        toggleButton.setVisibility(VISIBLE);
        statusBar.setText("Com-X.life");
        webView.loadUrl(prefs.getString("last_url", "https://com-x.life"));
    }

    public void onPickResult(int req, int res, Intent data) {
        if (req != 1001 || res != android.app.Activity.RESULT_OK || data == null) return;
        List<android.net.Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                uris.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (!uris.isEmpty()) ComicActions.translateLocal(this, uris);
    }

    void addPageToReader(Models.Page page) {
        if (!showingTranslation) {
            showingTranslation = true;
            homeContainer.setVisibility(GONE);
            webView.setVisibility(GONE);
            readerOverlay.setVisibility(VISIBLE);
            toggleButton.setVisibility(VISIBLE);
            toggleButton.setText("Сайт");
        }
        translatedPages.add(page);
        ZoomablePageView pv = new ZoomablePageView(getContext(), page);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 8, 0, 8);
        pv.setLayoutParams(lp);
        pagesContainer.addView(pv);
    }

    void toggleTranslation() {
        if (translatedPages.isEmpty()) {
            Toast.makeText(getContext(), "Сначала переведите комикс", Toast.LENGTH_SHORT).show();
            return;
        }
        if (showingTranslation) {
            showingTranslation = false;
            readerOverlay.setVisibility(GONE);
            webView.setVisibility(VISIBLE);
            toggleButton.setText("Перевод");
            statusBar.setText("Режим сайта");
        } else {
            showingTranslation = true;
            webView.setVisibility(GONE);
            readerOverlay.setVisibility(VISIBLE);
            toggleButton.setText("Сайт");
            statusBar.setText("Режим чтения перевода");
        }
    }

    Bitmap captureWebView() {
        if (webView.getWidth() == 0 || webView.getHeight() == 0) return null;
        Bitmap bmp = Bitmap.createBitmap(webView.getWidth(), webView.getHeight(), Bitmap.Config.ARGB_8888);
        webView.draw(new Canvas(bmp));
        return bmp;
    }

    Bitmap captureCurrentView() {
        if (showingTranslation && translatedScroll.getWidth() > 0 && translatedScroll.getHeight() > 0) {
            Bitmap bmp = Bitmap.createBitmap(translatedScroll.getWidth(), translatedScroll.getHeight(), Bitmap.Config.ARGB_8888);
            translatedScroll.draw(new Canvas(bmp));
            return bmp;
        }
        return captureWebView();
    }
}
