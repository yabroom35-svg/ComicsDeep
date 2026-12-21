package com.comicreader.app;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;

public class BubbleZoomDialog {

    public static void show(Context ctx, Models.Bubble bubble, Bitmap pageBitmap) {
        float pad = 24f;
        RectF cropRect = new RectF(
                Math.max(0, bubble.rect.left - pad),
                Math.max(0, bubble.rect.top - pad),
                Math.min(pageBitmap.getWidth(), bubble.rect.right + pad),
                Math.min(pageBitmap.getHeight(), bubble.rect.bottom + pad)
        );
        int cw = Math.max(1, (int) cropRect.width());
        int ch = Math.max(1, (int) cropRect.height());
        Bitmap crop = Bitmap.createBitmap(pageBitmap, (int) cropRect.left, (int) cropRect.top, cw, ch);
        Bitmap zoomed = crop.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(zoomed);

        RectF local = new RectF(
                bubble.rect.left - cropRect.left,
                bubble.rect.top - cropRect.top,
                bubble.rect.right - cropRect.left,
                bubble.rect.bottom - cropRect.top
        );
        ComicDrawer.eraseRect(c, local, bubble.bgColor);
        ComicDrawer.drawText(c, local, bubble.translatedText, bubble.textColor,
                1, local.height() * 0.55f, false, 10f);

        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(new ZoomView(ctx, zoomed, dialog));
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.parseColor("#CC000000")));
            w.setLayout(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
    }

    static class ZoomView extends View {
        private final Bitmap bmp;
        private final Dialog dialog;

        ZoomView(Context ctx, Bitmap bmp, Dialog d) {
            super(ctx);
            this.bmp = bmp;
            this.dialog = d;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(Color.parseColor("#CC000000"));
            float maxW = getWidth() * 0.92f;
            float maxH = getHeight() * 0.72f;
            float sc = Math.min(maxW / bmp.getWidth(), maxH / bmp.getHeight());
            if (sc < 0.6f) sc = 0.6f;
            float dw = bmp.getWidth() * sc;
            float dh = bmp.getHeight() * sc;
            float l = (getWidth() - dw) / 2f;
            float t = (getHeight() - dh) / 2f;

            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(Color.WHITE);
            canvas.drawRoundRect(new RectF(l - 14, t - 14, l + dw + 14, t + dh + 14), 28f, 28f, bg);
            canvas.drawBitmap(bmp, null, new RectF(l, t, l + dw, t + dh),
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP) dialog.dismiss();
            return true;
        }
    }
}
