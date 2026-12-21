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
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ComicReaderLayout extends FrameLayout {

    WebView webView;
    ScrollView translatedScroll;
    LinearLayout pagesContainer;
    LinearLayout homeContainer;
    FrameLayout readerOverlay;
    TextView statusBar, toggleButton;
    HorizontalScrollView bottomBar;
    LinearLayout bubbleCard;
    TextView cardRu, cardOrig;
    SharedPreferences prefs;

    final Handler mainHandler = new Handler(Looper.getMainLooper());
    final ExecutorService executor = Executors.newSingleThreadExecutor();
    final ExecutorService analyzer = Executors.newSingleThreadExecutor();
    boolean showingTranslation = false, busy = false, analyzing = false;
    final List<Models.Page> translatedPages = new ArrayList<>();
    final List<PageReaderView> pageViews = new ArrayList<>();

    public ComicReaderLayout(Context ctx) {
        super(ctx);
        Models.initFont(ctx);
        prefs = ctx.getSharedPreferences("comic_prefs", Context.MODE_PRIVATE);
        Models.ONLINE_TRANSLATE = prefs.getBoolean("translate_online", true);
        buildUi();
        showHome();
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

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
        addView(webView, new LayoutParams(-1, -1));

        readerOverlay = new FrameLayout(getContext());
        readerOverlay.setBackgroundColor(Color.parseColor("#121218"));
        readerOverlay.setVisibility(GONE);
        translatedScroll = new ScrollView(getContext());
        translatedScroll.setBackgroundColor(Color.parseColor("#121218"));
        pagesContainer = new LinearLayout(getContext());
        pagesContainer.setOrientation(LinearLayout.VERTICAL);
        pagesContainer.setPadding(0, dp(44), 0, dp(80));
        translatedScroll.addView(pagesContainer);
        readerOverlay.addView(translatedScroll, new LayoutParams(-1, -1));
        addView(readerOverlay, new LayoutParams(-1, -1));

        homeContainer = new LinearLayout(getContext());
        homeContainer.setOrientation(LinearLayout.VERTICAL);
        homeContainer.setBackgroundColor(Color.parseColor("#121218"));
        homeContainer.setPadding(dp(20), dp(80), dp(20), dp(20));
        homeContainer.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = new TextView(getContext());
        title.setText("COMIC READER");
        title.setTextColor(Color.parseColor("#FFD700"));
        title.setTextSize(34f);
        title.setTypeface(Models.comicFont());
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(10), 0, dp(28));
        homeContainer.addView(title);
        homeContainer.addView(bigBtn("Мои комиксы / CBZ", "#E94560", v -> ComicActions.pickComics(this)));
        homeContainer.addView(bigBtn("Com-X.life", "#00D4FF", v -> openComX()));
        homeContainer.addView(bigBtn("Настройки", "#FFD700", v -> ComicActions.showSettings(this)));
        addView(homeContainer, new LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setBackgroundColor(Color.parseColor("#66000000"));
        top.setPadding(dp(12), dp(8), dp(12), dp(8));
        statusBar = new TextView(getContext());
        statusBar.setText("ComicReader");
        statusBar.setTextColor(Color.WHITE);
        statusBar.setTextSize(13f);
        statusBar.setSingleLine(true);
        statusBar.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(statusBar, new LinearLayout.LayoutParams(0, -2, 1f));
        toggleButton = new TextView(getContext());
        toggleButton.setText("Сайт");
        toggleButton.setTextColor(Color.parseColor("#FFD700"));
        toggleButton.setTextSize(12f);
        toggleButton.setTypeface(Models.comicFont());
        toggleButton.setPadding(dp(10), dp(4), dp(10), dp(4));
        toggleButton.setVisibility(GONE);
        toggleButton.setOnClickListener(v -> openComX());
        top.addView(toggleButton);
        LayoutParams topLp = new LayoutParams(-1, -2);
        topLp.gravity = Gravity.TOP;
        addView(top, topLp);

        bottomBar = new HorizontalScrollView(getContext());
        bottomBar.setHorizontalScrollBarEnabled(false);
        bottomBar.setBackgroundColor(Color.parseColor("#66000000"));
        bottomBar.setVisibility(GONE);
        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(10));
        bar.addView(pill("Меню", "#AA222222", v -> showHome()));
        bar.addView(pill("Все переводы", "#AA00D4FF", v -> showAllTranslations()));
        bar.addView(pill("Анализ", "#AAE94560", v -> analyzePendingPagesAsync()));
        bar.addView(pill("Персонаж", "#AAFFD700", v -> ComicActions.startCharacterPick(this)));
        bar.addView(pill("Настройки", "#AA555555", v -> ComicActions.showSettings(this)));
        bottomBar.addView(bar);
        LayoutParams botLp = new LayoutParams(-1, -2);
        botLp.gravity = Gravity.BOTTOM;
        addView(bottomBar, botLp);

        bubbleCard = new LinearLayout(getContext());
        bubbleCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#F21B1B26"));
        gd.setCornerRadius(dp(16));
        gd.setStroke(dp(2), Color.parseColor("#FFD700"));
        bubbleCard.setBackground(gd);
        bubbleCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        bubbleCard.setVisibility(GONE);
        LinearLayout cardTop = new LinearLayout(getContext());
        cardTop.setOrientation(LinearLayout.HORIZONTAL);
        TextView cardTitle = new TextView(getContext());
        cardTitle.setText("Перевод");
        cardTitle.setTextColor(Color.parseColor("#FFD700"));
        cardTitle.setTextSize(12f);
        cardTitle.setTypeface(Models.comicFont());
        cardTop.addView(cardTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView close = new TextView(getContext());
        close.setText("×");
        close.setTextColor(Color.WHITE);
        close.setTextSize(22f);
        close.setPadding(dp(12), 0, dp(4), 0);
        close.setOnClickListener(v -> bubbleCard.setVisibility(GONE));
        cardTop.addView(close);
        bubbleCard.addView(cardTop);
        cardOrig = new TextView(getContext());
        cardOrig.setTextColor(Color.parseColor("#9CA3AF"));
        cardOrig.setTextSize(11f);
        cardOrig.setPadding(0, dp(2), 0, dp(4));
        bubbleCard.addView(cardOrig);
        cardRu = new TextView(getContext());
        cardRu.setTextColor(Color.WHITE);
        cardRu.setTextSize(16f);
        cardRu.setTypeface(Models.comicFont());
        bubbleCard.addView(cardRu);
        LayoutParams cardLp = new LayoutParams(-1, -2);
        cardLp.gravity = Gravity.BOTTOM;
        cardLp.setMargins(dp(12), 0, dp(12), dp(68));
        addView(bubbleCard, cardLp);
    }

    private TextView bigBtn(String label, String color, OnClickListener l) {
        TextView b = new TextView(getContext());
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(20f);
        b.setTypeface(Models.comicFont());
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(20), dp(24), dp(20), dp(24));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#B3" + color.substring(1)));
        gd.setCornerRadius(dp(22));
        gd.setStroke(dp(3), Color.WHITE);
        b.setBackground(gd);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(10), 0, dp(10));
        b.setLayoutParams(lp);
        return b;
    }

    private TextView pill(String label, String color, OnClickListener l) {
        TextView b = new TextView(getContext());
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13f);
        b.setTypeface(Models.comicFont());
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(color));
        gd.setCornerRadius(dp(32));
        gd.setStroke(dp(1), Color.WHITE);
        b.setBackground(gd);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(5), 0, dp(5), 0);
        b.setLayoutParams(lp);
        return b;
    }

    void showHome() {
        homeContainer.setVisibility(VISIBLE);
        webView.setVisibility(GONE);
        readerOverlay.setVisibility(GONE);
        bottomBar.setVisibility(GONE);
        toggleButton.setVisibility(GONE);
        bubbleCard.setVisibility(GONE);
        statusBar.setText("ComicReader");
    }

    private void openComX() {
        homeContainer.setVisibility(GONE);
        readerOverlay.setVisibility(GONE);
        webView.setVisibility(VISIBLE);
        bottomBar.setVisibility(VISIBLE);
        toggleButton.setVisibility(GONE);
        bubbleCard.setVisibility(GONE);
        statusBar.setText("Com-X.life");
        webView.loadUrl(prefs.getString("last_url", "https://com-x.life"));
    }

    public void onPickResult(int req, int res, Intent data) {
        if (req != 1001 || res != android.app.Activity.RESULT_OK || data == null) return;
        List<android.net.Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++)
                uris.add(data.getClipData().getItemAt(i).getUri());
        } else if (data.getData() != null) uris.add(data.getData());
        if (!uris.isEmpty()) ComicActions.loadLocal(this, uris);
    }

    void addPageToReader(Models.Page page) {
        if (!showingTranslation) {
            showingTranslation = true;
            homeContainer.setVisibility(GONE);
            webView.setVisibility(GONE);
            readerOverlay.setVisibility(VISIBLE);
            bottomBar.setVisibility(VISIBLE);
            toggleButton.setVisibility(VISIBLE);
            statusBar.setText("Чтение (оригинал)");
        }
        translatedPages.add(page);
        PageReaderView pv = new PageReaderView(getContext(), page, block -> showTranslationCard(page, block));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(6));
        pv.setLayoutParams(lp);
        pagesContainer.addView(pv);
        pageViews.add(pv);
    }

    private void showTranslationCard(Models.Page page, Models.TextBlock b) {
        cardOrig.setText(b.original);
        cardRu.setText(b.translated);
        bubbleCard.setVisibility(VISIBLE);
        statusBar.setText("Нажмите на другое облачко");
    }

    void analyzePendingPagesAsync() {
        if (analyzing) return;
        final List<PageReaderView> todo = new ArrayList<>();
        for (PageReaderView pv : pageViews) if (!pv.page.analyzed) todo.add(pv);
        if (todo.isEmpty()) {
            statusBar.setText("Текст уже распознан. Нажмите на облачко");
            return;
        }
        analyzing = true;
        statusBar.setText("Фоновый анализ текста...");
        analyzer.execute(() -> {
            try {
                TextRecognizer rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                Translator tr = PageAnalyzerHelper.createTranslator();
                Tasks.await(tr.downloadModelIfNeeded());
                int done = 0;
                for (PageReaderView pv : todo) {
                    if (pv.page.analyzed) continue;
                    PageAnalyzer.analyze(pv.page, rec, tr);
                    done++;
                    final int d = done, tot = todo.size();
                    mainHandler.post(() -> {
                        pv.invalidate();
                        statusBar.setText("Анализ страниц: " + d + " / " + tot);
                    });
                }
                mainHandler.post(() -> {
                    analyzing = false;
                    statusBar.setText("Готово: нажмите на облачко для перевода");
                });
            } catch (Exception e) {
                analyzing = false;
                mainHandler.post(() -> statusBar.setText("Ошибка анализа: " + e.getMessage()));
            }
        });
    }

    private void showAllTranslations() {
        List<Models.TextBlock> all = new ArrayList<>();
        for (Models.Page p : translatedPages) if (p.blocks != null) all.addAll(p.blocks);
        if (all.isEmpty()) {
            Toast.makeText(getContext(), "Текст ещё не распознан", Toast.LENGTH_SHORT).show();
            return;
        }
        ScrollView sv = new ScrollView(getContext());
        LinearLayout ll = new LinearLayout(getContext());
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setPadding(dp(20), dp(12), dp(20), dp(12));
        for (int i = 0; i < all.size(); i++) {
            Models.TextBlock b = all.get(i);
            TextView ru = new TextView(getContext());
            ru.setText((i + 1) + ". " + b.translated);
            ru.setTextColor(Color.WHITE);
            ru.setTextSize(15f);
            ru.setTypeface(Models.comicFont());
            ll.addView(ru);
            TextView or = new TextView(getContext());
            or.setText(b.original);
            or.setTextColor(Color.parseColor("#9CA3AF"));
            or.setTextSize(11f);
            or.setPadding(0, 0, 0, dp(10));
            ll.addView(or);
        }
        sv.addView(ll);
        new android.app.AlertDialog.Builder(getContext())
                .setTitle("Переводы (" + all.size() + ")")
                .setView(sv)
                .setPositiveButton("Закрыть", null)
                .show();
    }

    Bitmap captureWebView() {
        if (webView.getWidth() == 0 || webView.getHeight() == 0) return null;
        Bitmap bmp = Bitmap.createBitmap(webView.getWidth(), webView.getHeight(), Bitmap.Config.ARGB_8888);
        webView.draw(new Canvas(bmp));
        return bmp;
    }

    Bitmap getCurrentBitmap() {
        if (showingTranslation && !translatedPages.isEmpty()) return translatedPages.get(0).bitmap;
        return captureWebView();
    }
}
