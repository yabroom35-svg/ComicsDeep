package com.comicreader.app;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import java.util.HashMap;
import java.util.Map;

public class ComicDrawer {

    public static void drawBubble(Canvas canvas, RectF rect, String text, int bgColor, int textColor) {
        Paint erase = new Paint(Paint.ANTI_ALIAS_FLAG);
        erase.setColor(bgColor);
        float w = rect.width(), h = rect.height();
        if (Math.abs(w - h) / Math.max(w, h) < 0.35f) {
            canvas.drawOval(rect, erase);
        } else {
            canvas.drawRoundRect(rect, 16f, 16f, erase);
        }
        drawComicText(canvas, rect, text, textColor);
    }

    public static void drawComicText(Canvas canvas, RectF rect, String text, int textColor) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(24f, rect.width() - 6f);
        float maxH = Math.max(16f, rect.height() - 4f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.CENTER);

        StaticLayout best = null;
        float start = Math.min(32f, maxH * 0.85f);
        for (float sz = start; sz >= 7f; sz -= 1f) {
            tp.setTextSize(sz);
            StaticLayout sl = new StaticLayout(text, tp, (int) maxW, Layout.Alignment.ALIGN_CENTER, 0.95f, 0f, false);
            best = sl;
            if (sl.getHeight() <= maxH) break;
        }
        if (best == null) return;

        TextPaint stroke = new TextPaint(tp);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(Models.isLight(textColor) ? Color.BLACK : Color.WHITE);
        stroke.setStrokeWidth(Math.max(2f, tp.getTextSize() * 0.12f));
        stroke.setStrokeJoin(Paint.Join.ROUND);

        float tx = rect.left + (rect.width() - maxW) / 2f;
        float ty = rect.top + (rect.height() - best.getHeight()) / 2f;
        if (ty < rect.top) ty = rect.top;

        canvas.save();
        canvas.translate(tx, ty);
        new StaticLayout(text, stroke, (int) maxW, Layout.Alignment.ALIGN_CENTER, 0.95f, 0f, false).draw(canvas);
        best.draw(canvas);
        canvas.restore();
    }

    public static int dominantColor(android.graphics.Bitmap bmp, RectF rect) {
        int left = Math.max(0, (int) rect.left);
        int top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right);
        int bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) return Color.WHITE;

        Map<Integer, Integer> hist = new HashMap<>();
        int sx = Math.max(1, (right - left) / 28);
        int sy = Math.max(1, (bottom - top) / 28);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                int qr = (Color.red(c) >> 4) << 4;
                int qg = (Color.green(c) >> 4) << 4;
                int qb = (Color.blue(c) >> 4) << 4;
                int key = Color.rgb(qr, qg, qb);
                hist.put(key, hist.getOrDefault(key, 0) + 1);
            }
        }
        int best = Color.WHITE, bestN = -1;
        for (Map.Entry<Integer, Integer> e : hist.entrySet()) {
            if (e.getValue() > bestN) {
                bestN = e.getValue();
                best = e.getKey();
            }
        }
        return best;
    }
}
