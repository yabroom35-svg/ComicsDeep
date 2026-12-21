package com.comicreader.app;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;

public class TranslatedPageView extends View {

    private final ComicProcessor.Page page;
    private final Matrix matrix = new Matrix();
    private final Matrix invMatrix = new Matrix();
    private long lastTapTime = 0;
    private float lastTapX = 0, lastTapY = 0;

    public TranslatedPageView(Context ctx, ComicProcessor.Page page) {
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
        float bx = pts[0], by = pts[1];
        for (ComicProcessor.Bubble b : page.bubbles) {
            if (b.rect.contains(bx, by)) {
                BubbleZoomDialog.show(getContext(), b, page.bitmap);
                return;
            }
        }
    }
}
