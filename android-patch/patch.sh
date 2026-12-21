#!/usr/bin/env bash
set -e

TARGET_DIR="android/app/src/main/java/com/comicreader/app"
mkdir -p "$TARGET_DIR"

cat > "$TARGET_DIR/MainActivity.java" << 'EOF'
package com.comicreader.app;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(new ComicReaderLayout(this));
    }
}
EOF

cat > "$TARGET_DIR/ComicReaderLayout.java" << 'EOF'
package com.comicreader.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Base64;
import android.view.*;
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

import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ComicReaderLayout extends FrameLayout {

    private WebView webView;
    private ImageView translatedOverlay;
    private ScrollView translatedScroll;
    private TextView statusBar;
    private SharedPreferences prefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private boolean showingTranslation = false;
    private Bitmap lastCapturedBitmap;

    public ComicReaderLayout(Context context) {
        super(context);
        prefs = context.getSharedPreferences("comic_prefs", Context.MODE_PRIVATE);
        initUI();
        loadUrl(prefs.getString("last_url", "https://com-x.life"));
    }

    private void initUI() {
        setBackgroundColor(Color.parseColor("#121218"));

        webView = new WebView(getContext());
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        webView.setWebViewClient(new WebViewClient());
        addView(webView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        translatedScroll = new ScrollView(getContext());
        translatedScroll.setVisibility(GONE);
        translatedScroll.setBackgroundColor(Color.BLACK);
        translatedOverlay = new ImageView(getContext());
        translatedOverlay.setAdjustViewBounds(true);
        translatedOverlay.setScaleType(ImageView.ScaleType.FIT_CENTER);
        translatedScroll.addView(translatedOverlay);
        addView(translatedScroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        statusBar = new TextView(getContext());
        statusBar.setText("ComicReader • com-x.life");
        statusBar.setTextColor(Color.BLACK);
        statusBar.setTextSize(14f);
        statusBar.setTypeface(Typeface.create("casual", Typeface.BOLD));
        statusBar.setGravity(Gravity.CENTER);
        statusBar.setBackgroundColor(Color.parseColor("#FFD700"));
        statusBar.setPadding(12, 18, 12, 18);
        LayoutParams topLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        addView(statusBar, topLp);

        LinearLayout bar = new LinearLayout(getContext());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.parseColor("#1E1E2A"));
        bar.setPadding(8, 8, 8, 8);

        bar.addView(makeComicButton("🌐", "#00D4FF", v -> showUrlDialog()));
        bar.addView(makeComicButton("✨", "#FFD700", v -> translateCurrentScreen()));
        bar.addView(makeComicButton("🦸", "#FF3B30", v -> startCharacterSelection()));
        bar.addView(makeComicButton("👁", "#7CFC00", v -> toggleTranslationView()));
        bar.addView(makeComicButton("⚙", "#FFFFFF", v -> showSettingsDialog()));

        LayoutParams bottomLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bottomLp.gravity = Gravity.BOTTOM;
        addView(bar, bottomLp);
    }

    private TextView makeComicButton(String text, String colorHex, OnClickListener listener) {
        TextView btn = new TextView(getContext());
        btn.setText(text);
        btn.setTextColor(Color.BLACK);
        btn.setTextSize(20f);
        btn.setTypeface(Typeface.create("casual", Typeface.BOLD));
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(10, 18, 10, 18);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(colorHex));
        gd.setCornerRadius(16f);
        gd.setStroke(5, Color.BLACK);
        btn.setBackground(gd);
        btn.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(4, 0, 4, 0);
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
        Bitmap original = captureWebView();
        if (original == null) {
            Toast.makeText(getContext(), "Страница ещё не загружена", Toast.LENGTH_SHORT).show();
            return;
        }
        lastCapturedBitmap = original;
        statusBar.setText("Распознаю текст и перевожу...");

        executor.execute(() -> {
            try {
                Bitmap result = processTranslation(original);
                mainHandler.post(() -> {
                    translatedOverlay.setImageBitmap(result);
                    translatedScroll.setVisibility(VISIBLE);
                    webView.setVisibility(GONE);
                    showingTranslation = true;
                    statusBar.setText("Готово! Нажмите 👁 для возврата к сайту");
                });
            } catch (Exception e) {
                mainHandler.post(() -> statusBar.setText("Ошибка перевода: " + e.getMessage()));
            }
        });
    }

    private Bitmap processTranslation(Bitmap original) throws Exception {
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        InputImage image = InputImage.fromBitmap(original, 0);
        Text result = Tasks.await(recognizer.process(image));

        List<Text.Line> lines = new ArrayList<>();
        for (Text.TextBlock block : result.getTextBlocks()) {
            lines.addAll(block.getLines());
        }

        TranslatorOptions options = new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.RUSSIAN)
                .build();
        Translator translator = Translation.getClient(options);
        Tasks.await(translator.downloadModelIfNeeded());

        Bitmap mutable = original.copy(Bitmap.Config.ARGB_8888, true);
        Canvas canvas = new Canvas(mutable);

        Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTypeface(Typeface.create("casual", Typeface.BOLD));
        textPaint.setTextAlign(Paint.Align.CENTER);

        Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(Color.BLACK);
        strokePaint.setStrokeWidth(6f);
        strokePaint.setTextAlign(Paint.Align.CENTER);
        strokePaint.setTypeface(Typeface.create("casual", Typeface.BOLD));

        for (Text.Line line : lines) {
            Rect box = line.getBoundingBox();
            if (box == null) continue;
            String text = line.getText();
            if (text == null || text.trim().isEmpty()) continue;

            int bgColor = estimateBackgroundColor(original, box);
            fillPaint.setColor(bgColor);
            RectF padded = new RectF(box.left - 4, box.top - 4, box.right + 4, box.bottom + 4);
            canvas.drawRoundRect(padded, 10, 10, fillPaint);

            String translated = Tasks.await(translator.translate(text));

            float textSize = Math.min(padded.height() * 0.85f, 38f);
            textPaint.setTextSize(textSize);
            strokePaint.setTextSize(textSize);
            while (textSize > 10f && textPaint.measureText(translated) > padded.width() * 0.92f) {
                textSize -= 1.5f;
                textPaint.setTextSize(textSize);
                strokePaint.setTextSize(textSize);
            }

            float cx = padded.centerX();
            float cy = padded.centerY() - ((textPaint.descent() + textPaint.ascent()) / 2f);

            textPaint.setColor(Color.WHITE);
            canvas.drawText(translated, cx, cy, strokePaint);
            canvas.drawText(translated, cx, cy, textPaint);
        }

        return mutable;
    }

    private int estimateBackgroundColor(Bitmap bmp, Rect rect) {
        long r = 0, g = 0, b = 0;
        int count = 0;
        int left = Math.max(0, rect.left - 6);
        int right = Math.min(bmp.getWidth() - 1, rect.right + 6);
        int top = Math.max(0, rect.top - 6);
        int bottom = Math.min(bmp.getHeight() - 1, rect.bottom + 6);

        for (int x = left; x <= right; x += 4) {
            for (int y : new int[]{top, bottom}) {
                int c = bmp.getPixel(x, y);
                r += Color.red(c); g += Color.green(c); b += Color.blue(c); count++;
            }
        }
        for (int y = top; y <= bottom; y += 4) {
            for (int x : new int[]{left, right}) {
                int c = bmp.getPixel(x, y);
                r += Color.red(c); g += Color.green(c); b += Color.blue(c); count++;
            }
        }
        if (count == 0) return Color.WHITE;
        return Color.rgb((int) (r / count), (int) (g / count), (int) (b / count));
    }

    private void toggleTranslationView() {
        if (translatedOverlay.getDrawable() == null) return;
        showingTranslation = !showingTranslation;
        if (showingTranslation) {
            webView.setVisibility(GONE);
            translatedScroll.setVisibility(VISIBLE);
            statusBar.setText("Режим: перевод");
        } else {
            translatedScroll.setVisibility(GONE);
            webView.setVisibility(VISIBLE);
            statusBar.setText("Режим: сайт");
        }
    }

    private void startCharacterSelection() {
        Bitmap bmp = showingTranslation && lastCapturedBitmap != null ? lastCapturedBitmap : captureWebView();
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
                Toast.makeText(getContext(), "Введите бесплатный Gemini API ключ в настройках ⚙", Toast.LENGTH_LONG).show();
                showSettingsDialog();
            });
            return;
        }

        executor.execute(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                crop.compress(Bitmap.CompressFormat.JPEG, 80, baos);
                String base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);

                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent?key=" + apiKey);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);

                String jsonBody = "{\"contents\":[{\"parts\":[" +
                        "{\"text\":\"Это персонаж из комикса. Кратко опиши его на русском: имя (если видно), кто это, способности и роль (3-5 предложений).\"}," +
                        "{\"inline_data\":{\"mime_type\":\"image/jpeg\",\"data\":\"" + base64 + "\"}}" +
                        "]}]}";

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                }

                int code = conn.getResponseCode();
                InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);

                String responseStr = sb.toString();
                String summary;
                try {
                    JSONObject json = new JSONObject(responseStr);
                    summary = json.getJSONArray("candidates")
                            .getJSONObject(0)
                            .getJSONObject("content")
                            .getJSONArray("parts")
                            .getJSONObject(0)
                            .getString("text");
                } catch (Exception parseErr) {
                    summary = "Ответ API: " + responseStr;
                }

                final String finalSummary = summary;
                mainHandler.post(() -> {
                    statusBar.setText("Сводка по персонажу готова");
                    new AlertDialog.Builder(getContext())
                            .setTitle("🦸 Сводка по персонажу")
                            .setMessage(finalSummary)
                            .setPositiveButton("Круто!", null)
                            .show();
                });
            } catch (Exception e) {
                mainHandler.post(() -> statusBar.setText("Ошибка Gemini: " + e.getMessage()));
            }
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
                .setTitle("⚙ Настройки")
                .setView(layout)
                .setPositiveButton("Сохранить", (d, w) -> {
                    prefs.edit().putString("gemini_key", keyInput.getText().toString().trim()).apply();
                })
                .setNegativeButton("Закрыть", null)
                .show();
    }

    static class CharacterSelectView extends View {
        private final Bitmap bitmap;
        private final OnCropListener listener;
        private RectF selection = null;
        private float startX, startY;
        private final RectF drawRect = new RectF();
        private final Matrix matrix = new Matrix();

        interface OnCropListener { void onCrop(Bitmap crop); }

        CharacterSelectView(Context ctx, Bitmap bmp, OnCropListener listener) {
            super(ctx);
            this.bitmap = bmp;
            this.listener = listener;
            setBackgroundColor(Color.parseColor("#CC000000"));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            drawRect.set(0, 0, getWidth(), getHeight());
            matrix.setRectToRect(new RectF(0, 0, bitmap.getWidth(), bitmap.getHeight()), drawRect, Matrix.ScaleToFit.CENTER);
            canvas.drawBitmap(bitmap, matrix, null);

            if (selection != null) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setStyle(Paint.Style.STROKE);
                p.setColor(Color.YELLOW);
                p.setStrokeWidth(8f);
                canvas.drawRect(selection, p);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX(), y = event.getY();
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = x; startY = y;
                    selection = new RectF(x, y, x, y);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (selection != null) {
                        selection.set(Math.min(startX, x), Math.min(startY, y), Math.max(startX, x), Math.max(startY, y));
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (selection != null) {
                        if (selection.width() < 40 || selection.height() < 40) {
                            selection.set(x - 120, y - 120, x + 120, y + 120);
                        }
                        mapAndCrop();
                    }
                    return true;
            }
            return super.onTouchEvent(event);
        }

        private void mapAndCrop() {
            Matrix inv = new Matrix();
            matrix.invert(inv);
            RectF mapped = new RectF(selection);
            inv.mapRect(mapped);

            int left = Math.max(0, (int) mapped.left);
            int top = Math.max(0, (int) mapped.top);
            int right = Math.min(bitmap.getWidth(), (int) mapped.right);
            int bottom = Math.min(bitmap.getHeight(), (int) mapped.bottom);

            if (right - left < 20 || bottom - top < 20) return;
            Bitmap crop = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top);
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
            listener.onCrop(crop);
        }
    }
}
EOF

GRADLE_FILE="android/app/build.gradle"

cat >> "$GRADLE_FILE" << 'GRADLE_EOF'

dependencies {
    implementation "com.google.mlkit:text-recognition:16.0.1"
    implementation "com.google.mlkit:translate:17.0.3"
}
GRADLE_EOF

echo "Patch applied successfully."
