package com.comicreader.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

public class ZoomablePageView extends View {

    private final Models.Page page;
    private final Matrix matrix = new Matrix();
    private final Matrix invMatrix = new Matrix();
    private final ScaleGestureDetector scaleDetector;
    private final GestureDetector gestureDetector;
    private float scale = 1f, transX = 0f, transY = 0f;

    public ZoomablePageView(Context ctx, Models.Page page) {
        super(ctx);
        this.page = page;
        setBackgroundColor(Color.parseColor("#121218"));

        scaleDetector = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float old = scale;
                scale = Math.max(1f, Math.min(scale * d.getScaleFactor(), 5f));
                float f = scale / old;
                float fx = d.getFocusX() - getWidth() / 2f;
                float fy = d.getFocusY() - getHeight() / 2f;
                transX = fx - (fx - transX) * f;
                transY = fy - (fy - transY) * f;
                clamp();
                invalidate();
                return true;
            }
        });

        gestureDetector = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent e) {
                float[] pts = new float[]{e.getX(), e.getY()};
                invMatrix.mapPoints(pts);
                for (Models.Bubble b : page.bubbles) {
                    if (b.rect.contains(pts[0], pts[1])) {
                        BubbleZoomDialog.show(getContext(), b, page.bitmap);
                        return true;
                    }
                }
                if (scale > 1.1f) {
                    scale = 1f; transX = 0f; transY = 0f;
                } else {
                    scale = 2f; transX = 0f; transY = 0f;
                }
                invalidate();
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                if (scale > 1.01f) {
                    transX -= dx;
                    transY -= dy;
                    clamp();
                    invalidate();
                    return true;
                }
                return false;
            }
        });
    }

    private void clamp() {
        float maxX = Math.max(0f, (getWidth() * scale - getWidth()) / 2f);
        float maxY = Math.max(0f, (getHeight() * scale - getHeight()) / 2f);
        transX = Math.max(-maxX, Math.min(maxX, transX));
        transY = Math.max(-maxY, Math.min(maxY, transY));
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int bw = page.bitmap.getWidth();
        int bh = page.bitmap.getHeight();
        int h = bw > 0 ? (int) ((long) w * bh / bw) : w;
        setMeasuredDimension(w, Math.max(1, h));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        float fit = Math.min((float) w / page.bitmap.getWidth(), (float) h / page.bitmap.getHeight());
        matrix.reset();
        matrix.postTranslate(-page.bitmap.getWidth() / 2f, -page.bitmap.getHeight() / 2f);
        matrix.postScale(fit * scale, fit * scale);
        matrix.postTranslate(w / 2f + transX, h / 2f + transY);
        matrix.invert(invMatrix);

        canvas.drawBitmap(page.bitmap, matrix, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean zoomMode = e.getPointerCount() > 1 || scale > 1.01f;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(zoomMode);
        scaleDetector.onTouchEvent(e);
        gestureDetector.onTouchEvent(e);
        return true;
    }
}
