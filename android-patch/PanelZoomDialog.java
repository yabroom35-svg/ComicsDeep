package com.comicreader.app;

import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.*;
import android.widget.*;
import java.util.*;

public class PanelZoomDialog {

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    public static void show(Context ctx, Models.Page page, RectF seed) {
        if (page == null || page.bitmap == null) return;
        RectF panel = PanelFinder.findPanelRect(page.bitmap, seed);
        int pl = Math.max(0, (int) panel.left);
        int pt = Math.max(0, (int) panel.top);
        int pw = Math.min(page.bitmap.getWidth() - pl, Math.max(1, (int) panel.width()));
        int ph = Math.min(page.bitmap.getHeight() - pt, Math.max(1, (int) panel.height()));
        Bitmap panelBmp = Bitmap.createBitmap(page.bitmap, pl, pt, pw, ph);

        List<Models.TextBlock> local = new ArrayList<>();
        if (page.blocks != null) {
            for (Models.TextBlock b : page.blocks) {
                if (b.rect == null) continue;
                RectF r = new RectF(b.rect);
                RectF inter = new RectF(r);
                if (!inter.intersect(panel)) continue;
                float area = Math.max(1f, r.width() * r.height());
                if (inter.width() * inter.height() < area * 0.35f
                        && !panel.contains(r.centerX(), r.centerY())) continue;

                Models.TextBlock lb = new Models.TextBlock();
                lb.rect = new RectF(r.left - pl, r.top - pt, r.right - pl, r.bottom - pt);
                lb.original = b.original;
                lb.translated = b.translated;
                lb.bgColor = TextUtils.sampleBg(panelBmp, lb.rect);
                local.add(lb);
            }
        }

        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout root = new FrameLayout(ctx);
        root.setBackgroundColor(Color.parseColor("#111118"));

        PanelView view = new PanelView(ctx, panelBmp, local);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setBackgroundColor(Color.parseColor("#AA000000"));
        top.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));

        TextView title = new TextView(ctx);
        title.setText("Панель • Перевод");
        title.setTextColor(Color.WHITE);
        title.setTextSize(14f);
        title.setTypeface(Models.comicFont());
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView toggle = new TextView(ctx);
        toggle.setText("Оригинал");
        toggle.setTextColor(Color.parseColor("#FFD700"));
        toggle.setTextSize(13f);
        toggle.setTypeface(Models.comicFont());
        toggle.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
        top.addView(toggle);

        TextView close = new TextView(ctx);
        close.setText("✕");
        close.setTextColor(Color.WHITE);
        close.setTextSize(20f);
        close.setPadding(dp(ctx, 14), dp(ctx, 2), dp(ctx, 6), dp(ctx, 2));
        top.addView(close);

        toggle.setOnClickListener(v -> {
            view.showTrans = !view.showTrans;
            if (view.showTrans) {
                toggle.setText("Оригинал");
                title.setText("Панель • Перевод");
            } else {
                toggle.setText("Перевод");
                title.setText("Панель • Оригинал");
            }
            view.invalidate();
        });
        close.setOnClickListener(v -> d.dismiss());

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(-1, -2);
        topLp.gravity = Gravity.TOP;
        root.addView(top, topLp);

        TextView hint = new TextView(ctx);
        hint.setText("Щипок — масштаб • Перетаскивание — сдвиг • Двойной тап — сброс");
        hint.setTextColor(Color.parseColor("#CCCCCC"));
        hint.setTextSize(11f);
        hint.setGravity(Gravity.CENTER);
        hint.setBackgroundColor(Color.parseColor("#77000000"));
        hint.setPadding(dp(ctx, 8), dp(ctx, 6), dp(ctx, 8), dp(ctx, 6));
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(-1, -2);
        hintLp.gravity = Gravity.BOTTOM;
        root.addView(hint, hintLp);

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setLayout(-1, -1);
        }
        d.show();
    }

    static class PanelView extends View {
        final Bitmap bmp;
        final List<Models.TextBlock> blocks;
        boolean showTrans = true;
        final Matrix matrix = new Matrix();
        final Matrix invMatrix = new Matrix();
        final ScaleGestureDetector scaleDet;
        final GestureDetector tapDet;
        float scale = 1f, tx = 0f, ty = 0f;
        float lastX, lastY;

        PanelView(Context ctx, Bitmap bmp, List<Models.TextBlock> blocks) {
            super(ctx);
            this.bmp = bmp;
            this.blocks = blocks;
            setBackgroundColor(Color.parseColor("#111118"));

            scaleDet = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector d) {
                    float old = scale;
                    scale = Math.max(1f, Math.min(scale * d.getScaleFactor(), 7f));
                    float f = scale / old;
                    float fx = d.getFocusX() - getWidth() / 2f;
                    float fy = d.getFocusY() - getHeight() / 2f;
                    tx = fx - (fx - tx) * f;
                    ty = fy - (fy - ty) * f;
                    clamp();
                    invalidate();
                    return true;
                }
            });
            tapDet = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (scale > 1.1f) { scale = 1f; tx = 0f; ty = 0f; }
                    else { scale = 2.5f; tx = 0f; ty = 0f; }
                    invalidate();
                    return true;
                }
            });
        }

        private void clamp() {
            float maxX = Math.max(0f, (getWidth() * scale - getWidth()) / 2f);
            float maxY = Math.max(0f, (getHeight() * scale - getHeight()) / 2f);
            tx = Math.max(-maxX, Math.min(maxX, tx));
            ty = Math.max(-maxY, Math.min(maxY, ty));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bmp == null || getWidth() == 0 || getHeight() == 0) return;
            float fit = Math.min((float) getWidth() / bmp.getWidth(),
                    (float) getHeight() / bmp.getHeight()) * 0.94f;
            matrix.reset();
            matrix.postTranslate(-bmp.getWidth() / 2f, -bmp.getHeight() / 2f);
            matrix.postScale(fit * scale, fit * scale);
            matrix.postTranslate(getWidth() / 2f + tx, getHeight() / 2f + ty);
            matrix.invert(invMatrix);

            canvas.drawBitmap(bmp, matrix,
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));

            if (!showTrans || blocks == null || blocks.isEmpty()) return;

            RectF panelDst = new RectF(0, 0, bmp.getWidth(), bmp.getHeight());
            matrix.mapRect(panelDst);
            float dens = getResources().getDisplayMetrics().density;

            for (Models.TextBlock b : blocks) {
                if (b.translated == null || b.translated.trim().isEmpty()) continue;
                RectF dst = new RectF(b.rect);
                matrix.mapRect(dst);
                float pad = Math.max(3f * dens, Math.min(dst.width(), dst.height()) * 0.08f);
                RectF erase = new RectF(dst);
                erase.inset(-pad, -pad);
                erase.intersect(panelDst);
                if (erase.width() < 4 || erase.height() < 4) continue;

                Paint bgP = new Paint(Paint.ANTI_ALIAS_FLAG);
                bgP.setColor(b.bgColor);
                canvas.drawRoundRect(erase, 6f * dens, 6f * dens, bgP);

                int textColor = Models.isLight(b.bgColor) ? Color.parseColor("#111111") : Color.WHITE;
                drawFittedText(canvas, erase, b.translated, textColor, dens);
            }
        }

        private void drawFittedText(Canvas canvas, RectF rect, String text, int color, float dens) {
            float maxW = Math.max(10f, rect.width() - 4f * dens);
            float maxH = Math.max(8f, rect.height() - 2f * dens);
            TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(color);
            tp.setTypeface(Models.comicFont());
            tp.setTextAlign(Paint.Align.LEFT);

            float start = maxH * 0.88f;
            StaticLayout best = null;
            for (float sz = start; sz >= Math.max(5f, 4f * dens);
                 sz -= Math.max(0.6f, start / 36f)) {
                tp.setTextSize(sz);
                StaticLayout sl = new StaticLayout(text, tp, Math.max(1, (int) maxW),
                        Layout.Alignment.ALIGN_CENTER, 0.95f, 0f, false);
                best = sl;
                if (sl.getHeight() <= maxH) break;
            }
            if (best == null) return;
            float ty = rect.top + (rect.height() - best.getHeight()) / 2f;
            if (ty < rect.top) ty = rect.top;
            canvas.save();
            canvas.clipRect(rect);
            canvas.translate(rect.left + 2f * dens, ty);
            best.draw(canvas);
            canvas.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            scaleDet.onTouchEvent(e);
            tapDet.onTouchEvent(e);
            int act = e.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                lastX = e.getX();
                lastY = e.getY();
            } else if (act == MotionEvent.ACTION_MOVE && scale > 1.01f && e.getPointerCount() == 1) {
                tx += e.getX() - lastX;
                ty += e.getY() - lastY;
                lastX = e.getX();
                lastY = e.getY();
                clamp();
                invalidate();
            }
            return true;
        }
    }
}
