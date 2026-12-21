package com.comicreader.app;

import android.app.Dialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.FrameLayout;

public class BubbleZoomDialog {

    public static void show(Context ctx, ComicProcessor.Bubble bubble, Bitmap pageBitmap) {
        float margin = 24f;
        RectF cropRect = new RectF(
                Math.max(0, bubble.rect.left - margin),
                Math.max(0, bubble.rect.top - margin),
                Math.min(pageBitmap.getWidth(), bubble.rect.right + margin),
                Math.min(pageBitmap.getHeight(), bubble.rect.bottom + margin)
        );
        int cw = Math.max(1, (int) cropRect.width());
        int ch = Math.max(1, (int) cropRect.height());
        Bitmap crop = Bitmap.createBitmap(pageBitmap, (int) cropRect.left, (int) cropRect.top, cw, ch);
        Bitmap zoomed = crop.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(zoomed);

        RectF localBubble = new RectF(
                bubble.rect.left - cropRect.left,
                bubble.rect.top - cropRect.top,
                bubble.rect.right - cropRect.left,
                bubble.rect.bottom - cropRect.top
        );
        Paint erase = new Paint(Paint.ANTI_ALIAS_FLAG);
        erase.setColor(bubble.bgColor);
        c.drawRoundRect(localBubble, 12f, 12f, erase);
        ComicProcessor.drawFittedText(c, localBubble, bubble.translatedText, bubble.textColor);

        Dialog dialog = new Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(new ZoomView(ctx, zoomed, dialog));
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.parseColor("#CC000000")));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        dialog.show();
    }

    static class ZoomView extends View {
        private final Bitmap bmp;
        private final Dialog dialog;

        ZoomView(Context ctx, Bitmap bmp, Dialog dialog) {
            super(ctx);
            this.bmp = bmp;
            this.dialog = dialog;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(Color.parseColor("#CC000000"));
            int maxW = (int) (getWidth() * 0.92f);
            int maxH = (int) (getHeight() * 0.72f);
            float scale = Math.min((float) maxW / bmp.getWidth(), (float) maxH / bmp.getHeight());
            if (scale < 0.5f) scale = 0.5f;
            float dw = bmp.getWidth() * scale;
            float dh = bmp.getHeight() * scale;
            float left = (getWidth() - dw) / 2f;
            float top = (getHeight() - dh) / 2f;

            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(Color.WHITE);
            canvas.drawRoundRect(new RectF(left - 12, top - 12, left + dw + 12, top + dh + 12), 24f, 24f, bg);

            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            canvas.drawBitmap(bmp, null, new RectF(left, top, left + dw, top + dh), p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event.getAction() == MotionEvent.ACTION_UP) {
                dialog.dismiss();
            }
            return true;
        }
    }
}
