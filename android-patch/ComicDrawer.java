package com.comicreader.app;

import android.graphics.Bitmap;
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

    public static int sampleRingBg(Bitmap bmp, RectF rect) {
        int x1 = Math.max(0, (int) rect.left - 7);
        int y1 = Math.max(0, (int) rect.top - 7);
        int x2 = Math.min(bmp.getWidth() - 1, (int) rect.right + 7);
        int y2 = Math.min(bmp.getHeight() - 1, (int) rect.bottom + 7);
        int inL = Math.max(0, (int) rect.left - 1);
        int inT = Math.max(0, (int) rect.top - 1);
        int inR = Math.min(bmp.getWidth() - 1, (int) rect.right + 1);
        int inB = Math.min(bmp.getHeight() - 1, (int) rect.bottom + 1);

        Map<Integer, int[]> clusters = new HashMap<>();
        for (int y = y1; y <= y2; y += 2) {
            for (int x = x1; x <= x2; x += 2) {
                if (x >= inL && x <= inR && y >= inT && y <= inB) continue;
                int c = bmp.getPixel(x, y);
                int key = ((Color.red(c) >> 5) << 5) << 16
                        | ((Color.green(c) >> 5) << 5) << 8
                        | ((Color.blue(c) >> 5) << 5);
                int[] v = clusters.get(key);
                if (v == null) {
                    v = new int[]{0, 0, 0, 0};
                    clusters.put(key, v);
                }
                v[0]++;
                v[1] += Color.red(c);
                v[2] += Color.green(c);
                v[3] += Color.blue(c);
            }
        }

        int[] best = null;
        for (int[] v : clusters.values()) {
            if (best == null || v[0] > best[0]) best = v;
        }
        if (best != null && best[0] > 0) {
            return Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
        }
        return sampleBg(bmp, rect);
    }

    public static int sampleBg(Bitmap bmp, RectF rect) {
        int left = Math.max(0, (int) rect.left);
        int top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right);
        int bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) return Color.WHITE;

        Map<Integer, int[]> clusters = new HashMap<>();
        int sx = Math.max(1, (right - left) / 20);
        int sy = Math.max(1, (bottom - top) / 20);

        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                int lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3;
                if (lum < 90) continue;
                int key = ((Color.red(c) >> 5) << 5) << 16
                        | ((Color.green(c) >> 5) << 5) << 8
                        | ((Color.blue(c) >> 5) << 5);
                int[] v = clusters.get(key);
                if (v == null) {
                    v = new int[]{0, 0, 0, 0};
                    clusters.put(key, v);
                }
                v[0]++;
                v[1] += Color.red(c);
                v[2] += Color.green(c);
                v[3] += Color.blue(c);
            }
        }

        int[] best = null;
        for (int[] v : clusters.values()) {
            if (best == null || v[0] > best[0]) best = v;
        }
        if (best == null) return Color.WHITE;
        return Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
    }

    public static void eraseRect(Canvas canvas, RectF rect, int bgColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bgColor);
        canvas.drawRoundRect(rect, 6f, 6f, p);
    }

    public static void drawBubble(Canvas canvas, RectF rect, String text, int bgColor, int textColor) {
        eraseRect(canvas, rect, bgColor);
        drawComicText(canvas, rect, text, textColor);
    }

    public static void drawComicText(Canvas canvas, RectF rect, String text, int textColor) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(20f, rect.width() - 4f);
        float maxH = Math.max(14f, rect.height() - 2f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.LEFT);

        StaticLayout best = null;
        float start = Math.min(28f, maxH * 0.82f);
        for (float sz = start; sz >= 6f; sz -= 1f) {
            tp.setTextSize(sz);
            StaticLayout sl = new StaticLayout(
                    text, tp, Math.max(1, (int) maxW),
                    Layout.Alignment.ALIGN_CENTER, 0.95f, 0f, false);
            best = sl;
            if (sl.getHeight() <= maxH) break;
        }
        if (best == null) return;

        TextPaint stroke = new TextPaint(tp);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setColor(Models.isLight(textColor) ? Color.BLACK : Color.WHITE);
        stroke.setStrokeWidth(Math.max(1.5f, tp.getTextSize() * 0.1f));
        stroke.setStrokeJoin(Paint.Join.ROUND);

        float tx = rect.left + (rect.width() - maxW) / 2f;
        float ty = rect.top + (rect.height() - best.getHeight()) / 2f;
        if (ty < rect.top) ty = rect.top;

        canvas.save();
        canvas.translate(tx, ty);
        new StaticLayout(
                text, stroke, Math.max(1, (int) maxW),
                Layout.Alignment.ALIGN_CENTER, 0.95f, 0f, false).draw(canvas);
        best.draw(canvas);
        canvas.restore();
    }
}
