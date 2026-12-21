package com.comicreader.app;

import android.graphics.*;
import android.text.*;
import java.util.*;

public class ComicDrawer {
    public static class BgInfo {
        public int color;
        public float uniformity;
    }

    public static int sampleRingBg(Bitmap bmp, RectF rect) {
        int x1 = Math.max(0, (int) rect.left - 6), y1 = Math.max(0, (int) rect.top - 6);
        int x2 = Math.min(bmp.getWidth() - 1, (int) rect.right + 6), y2 = Math.min(bmp.getHeight() - 1, (int) rect.bottom + 6);
        Map<Integer, int[]> clusters = new HashMap<>();
        for (int y = y1; y <= y2; y += 2) {
            for (int x = x1; x <= x2; x += 2) {
                if (x >= rect.left - 1 && x <= rect.right + 1 && y >= rect.top - 1 && y <= rect.bottom + 1) continue;
                int c = bmp.getPixel(x, y);
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 85) continue;
                int key = ((Color.red(c) >> 5) << 5) << 16 | ((Color.green(c) >> 5) << 5) << 8 | ((Color.blue(c) >> 5) << 5);
                int[] v = clusters.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; clusters.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        int[] best = null;
        for (int[] v : clusters.values()) if (best == null || v[0] > best[0]) best = v;
        if (best != null && best[0] > 0) return Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
        return sampleBg(bmp, rect);
    }

    public static int sampleBg(Bitmap bmp, RectF rect) {
        int left = Math.max(0, (int) rect.left), top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right), bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) return Color.WHITE;
        Map<Integer, int[]> clusters = new HashMap<>();
        int sx = Math.max(1, (right - left) / 20), sy = Math.max(1, (bottom - top) / 20);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 85) continue;
                int key = ((Color.red(c) >> 5) << 5) << 16 | ((Color.green(c) >> 5) << 5) << 8 | ((Color.blue(c) >> 5) << 5);
                int[] v = clusters.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; clusters.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        int[] best = null;
        for (int[] v : clusters.values()) if (best == null || v[0] > best[0]) best = v;
        if (best == null) return Color.WHITE;
        return Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
    }

    public static BgInfo analyzeBg(Bitmap bmp, RectF rect) {
        BgInfo info = new BgInfo();
        int left = Math.max(0, (int) rect.left), top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right), bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) {
            info.color = Color.WHITE; info.uniformity = 1f; return info;
        }
        Map<Integer, int[]> clusters = new HashMap<>();
        int total = 0;
        int sx = Math.max(1, (right - left) / 24), sy = Math.max(1, (bottom - top) / 24);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 85) continue;
                int key = ((Color.red(c) >> 5) << 5) << 16 | ((Color.green(c) >> 5) << 5) << 8 | ((Color.blue(c) >> 5) << 5);
                int[] v = clusters.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; clusters.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
                total++;
            }
        }
        int[] best = null;
        for (int[] v : clusters.values()) if (best == null || v[0] > best[0]) best = v;
        if (best == null || total == 0) {
            info.color = Color.WHITE; info.uniformity = 1f; return info;
        }
        info.color = Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
        info.uniformity = (float) best[0] / total;
        return info;
    }

    public static void eraseRect(Canvas canvas, RectF rect, int bgColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bgColor);
        canvas.drawRoundRect(rect, 6f, 6f, p);
    }

    public static void drawBubble(Canvas canvas, RectF rect, String text, int bgColor, int textColor) {
        eraseRect(canvas, rect, bgColor);
        drawComicText(canvas, rect, text, textColor, 0f, true);
    }

    public static void drawComicText(Canvas canvas, RectF rect, String text, int textColor, float origLineH, boolean uniform) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(18f, rect.width() - 4f);
        float maxH = Math.max(12f, rect.height() - 2f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.LEFT);

        float cap = origLineH > 4f ? Math.min(30f, origLineH * 0.95f) : 26f;
        float start = Math.max(8f, Math.min(cap, maxH * 0.85f));
        StaticLayout best = null;
        for (float sz = start; sz >= 6.5f; sz -= 0.8f) {
            tp.setTextSize(sz);
            StaticLayout sl = new StaticLayout(text, tp, Math.max(1, (int) maxW), Layout.Alignment.ALIGN_CENTER, 0.95f, 1f, false);
            best = sl;
            if (sl.getHeight() <= maxH) break;
        }
        if (best == null) return;

        float tx = rect.left + (rect.width() - maxW) / 2f;
        float ty = rect.top + (rect.height() - best.getHeight()) / 2f;
        if (ty < rect.top) ty = rect.top;

        canvas.save();
        canvas.translate(tx, ty);
        if (!uniform) {
            TextPaint stroke = new TextPaint(tp);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setColor(Models.isLight(textColor) ? Color.BLACK : Color.WHITE);
            stroke.setStrokeWidth(Math.max(2f, tp.getTextSize() * 0.14f));
            stroke.setStrokeJoin(Paint.Join.ROUND);
            new StaticLayout(text, stroke, Math.max(1, (int) maxW), Layout.Alignment.ALIGN_CENTER, 0.95f, 1f, false).draw(canvas);
        }
        best.draw(canvas);
        canvas.restore();
    }
}
