package com.comicreader.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

public class CharacterSelectView extends View {

    public interface OnCropListener {
        void onCrop(Bitmap crop);
    }

    private final Bitmap bitmap;
    private final OnCropListener listener;
    private RectF selection = null;
    private float startX, startY;
    private final RectF drawRect = new RectF();
    private final Matrix matrix = new Matrix();

    public CharacterSelectView(Context ctx, Bitmap bmp, OnCropListener listener) {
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
            p.setColor(Color.parseColor("#FFD700"));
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
