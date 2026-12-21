package com.comicreader.app;

import android.content.Context;
import android.graphics.*;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

public class PageReaderView extends View {

    public interface OnBlockTap {
        void onTap(Models.TextBlock block);
    }

    public final Models.Page page;
    private final Matrix matrix = new Matrix();
    private final Matrix invMatrix = new Matrix();
    private final ScaleGestureDetector scaleDet;
    private final GestureDetector tapDet;

    private float scale = 1f, tx = 0f, ty = 0f;
    private float lastX, lastY;
    private Models.TextBlock selected;

    public PageReaderView(Context ctx, Models.Page page, OnBlockTap listener) {
        super(ctx);
        this.page = page;
        setBackgroundColor(Color.parseColor("#121218"));

        scaleDet = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float old = scale;
                scale = Math.max(1f, Math.min(scale * d.getScaleFactor(), 5f));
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

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                float[] pt = new float[]{e.getX(), e.getY()};
                invMatrix.mapPoints(pt);
                Models.TextBlock b = findBlock(pt[0], pt[1]);
                RectF seed;
                if (b != null) {
                    selected = b;
                    seed = new RectF(b.rect);
                } else {
                    selected = null;
                    seed = new RectF(pt[0] - 8, pt[1] - 8, pt[0] + 8, pt[1] + 8);
                }
                invalidate();
                PanelZoomDialog.show(getContext(), page, seed);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (scale > 1.1f) { scale = 1f; tx = 0f; ty = 0f; }
                else { scale = 2f; tx = 0f; ty = 0f; }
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
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int bw = page.bitmap.getWidth(), bh = page.bitmap.getHeight();
        int h = bw > 0 ? (int) ((long) w * bh / bw) : w;
        setMeasuredDimension(w, Math.max(1, h));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0 || page.bitmap == null) return;

        float fit = Math.min((float) w / page.bitmap.getWidth(), (float) h / page.bitmap.getHeight());
        matrix.reset();
        matrix.postTranslate(-page.bitmap.getWidth() / 2f, -page.bitmap.getHeight() / 2f);
        matrix.postScale(fit * scale, fit * scale);
        matrix.postTranslate(w / 2f + tx, h / 2f + ty);
        matrix.invert(invMatrix);

        canvas.drawBitmap(page.bitmap, matrix,
                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));

        if (page.analyzed && page.blocks != null && !page.blocks.isEmpty()) {
            Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
            hint.setStyle(Paint.Style.STROKE);
            hint.setColor(Color.argb(55, 0, 190, 255));
            hint.setStrokeWidth(2f);
            RectF dst = new RectF();
            for (Models.TextBlock b : page.blocks) {
                matrix.mapRect(dst, b.rect);
                canvas.drawRoundRect(dst, 8f, 8f, hint);
            }
            if (selected != null) {
                Paint sel = new Paint(Paint.ANTI_ALIAS_FLAG);
                sel.setStyle(Paint.Style.STROKE);
                sel.setColor(Color.parseColor("#FFD700"));
                sel.setStrokeWidth(4f);
                matrix.mapRect(dst, selected.rect);
                canvas.drawRoundRect(dst, 10f, 10f, sel);
            }
        }
    }

    private Models.TextBlock findBlock(float px, float py) {
        if (page.blocks == null || page.blocks.isEmpty()) return null;
        for (Models.TextBlock b : page.blocks) {
            RectF r = new RectF(b.rect);
            r.inset(-10f, -10f);
            if (r.contains(px, py)) return b;
        }
        Models.TextBlock nearest = null;
        float best = 80f;
        for (Models.TextBlock b : page.blocks) {
            float dx = Math.max(Math.max(b.rect.left - px, 0), px - b.rect.right);
            float dy = Math.max(Math.max(b.rect.top - py, 0), py - b.rect.bottom);
            float d = (float) Math.hypot(dx, dy);
            if (d < best) { best = d; nearest = b; }
        }
        return nearest;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        boolean zoomMode = e.getPointerCount() > 1 || scale > 1.01f;
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(zoomMode);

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
