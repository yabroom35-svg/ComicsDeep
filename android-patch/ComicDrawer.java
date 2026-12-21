package com.comicreader.app;

import android.graphics.*;
import android.text.*;
import java.util.*;

public class ComicDrawer {

    public static class BgInfo {
        public int color = Color.WHITE;
        public float uniformity = 0f;
        public float contrast = 0f;
    }

    public static BgInfo analyzeBg(Bitmap bmp, RectF rect) {
        BgInfo info = new BgInfo();
        int left = Math.max(0, (int) rect.left), top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right);
        int bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) {
            info.uniformity = 1f; info.contrast = 1f; return info;
        }
        Map<Integer, int[]> clusters = new HashMap<>();
        int total = 0, lightCount = 0;
        int sx = Math.max(1, (right - left) / 24);
        int sy = Math.max(1, (bottom - top) / 24);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                total++;
                int lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3;
                if (lum < 95) continue;
                lightCount++;
                int key = ((Color.red(c) >> 4) << 4) << 16
                        | ((Color.green(c) >> 4) << 4) << 8
                        | ((Color.blue(c) >> 4) << 4);
                int[] v = clusters.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; clusters.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        if (total == 0) { info.uniformity = 1f; info.contrast = 1f; return info; }
        int[] best = null;
        for (int[] v : clusters.values()) if (best == null || v[0] > best[0]) best = v;
        if (best == null || best[0] == 0) {
            info.color = Color.BLACK; info.uniformity = 0f; info.contrast = 0f; return info;
        }
        info.color = Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
        info.uniformity = lightCount > 0 ? (float) best[0] / lightCount : 0f;
        info.contrast = 1f - ((float) lightCount / total);
        return info;
    }

    public static int sampleRingBg(Bitmap bmp, RectF rect) {
        int x1 = Math.max(0, (int) rect.left - 7), y1 = Math.max(0, (int) rect.top - 7);
        int x2 = Math.min(bmp.getWidth() - 1, (int) rect.right + 7);
        int y2 = Math.min(bmp.getHeight() - 1, (int) rect.bottom + 7);
        Map<Integer, int[]> clusters = new HashMap<>();
        for (int y = y1; y <= y2; y += 2) {
            for (int x = x1; x <= x2; x += 2) {
                if (x >= rect.left - 1 && x <= rect.right + 1 && y >= rect.top - 1 && y <= rect.bottom + 1) continue;
                int c = bmp.getPixel(x, y);
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 80) continue;
                int key = ((Color.red(c) >> 4) << 4) << 16
                        | ((Color.green(c) >> 4) << 4) << 8
                        | ((Color.blue(c) >> 4) << 4);
                int[] v = clusters.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; clusters.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        int[] best = null;
        for (int[] v : clusters.values()) if (best == null || v[0] > best[0]) best = v;
        if (best == null || best[0] == 0) return Color.WHITE;
        return Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
    }

    public static void eraseRect(Canvas canvas, RectF rect, int bgColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bgColor);
        canvas.drawRect(rect, p);
    }

    public static void drawBubble(Canvas canvas, RectF rect, String text, int bgColor, int textColor) {
        eraseRect(canvas, rect, bgColor);
        drawComicText(canvas, rect, text, textColor, rect.height() * 0.55f, 1, false, 8f);
    }

    public static void drawComicText(Canvas canvas, RectF rect, String text, int textColor,
                                     float origLineH, int alignType, boolean stroke, float minSz) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(14f, rect.width() - 4f);
        float maxH = Math.max(10f, rect.height() - 2f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.LEFT);

        Layout.Alignment align = alignType == 0 ? Layout.Alignment.ALIGN_NORMAL
                : alignType == 2 ? Layout.Alignment.ALIGN_OPPOSITE
                : Layout.Alignment.ALIGN_CENTER;

        float cap = origLineH > 4f ? Math.min(28f, origLineH * 0.92f) : 22f;
        float start = Math.max(minSz, Math.min(cap, maxH * 0.88f));

        StaticLayout best = null;
        for (float sz = start; sz >= minSz; sz -= 0.7f) {
            tp.setTextSize(sz);
            StaticLayout sl = new StaticLayout(text, tp, Math.max(1, (int) maxW), align, 0.96f, 0f, false);
            best = sl;
            if (sl.getHeight() <= maxH) break;
        }
        if (best == null) {
            tp.setTextSize(minSz);
            best = new StaticLayout(text, tp, Math.max(1, (int) maxW), align, 0.96f, 0f, false);
        }

        float tx = rect.left + 2f;
        float ty = rect.top + Math.max(0f, (rect.height() - Math.min(best.getHeight(), maxH)) / 2f);

        canvas.save();
        canvas.clipRect(rect);
        canvas.translate(tx, ty);
        if (stroke) {
            TextPaint st = new TextPaint(tp);
            st.setStyle(Paint.Style.STROKE);
            st.setColor(Models.isLight(textColor) ? Color.BLACK : Color.WHITE);
            st.setStrokeWidth(Math.max(1.5f, tp.getTextSize() * 0.11f));
            st.setStrokeJoin(Paint.Join.ROUND);
            new StaticLayout(text, st, Math.max(1, (int) maxW), align, 0.96f, 0f, false).draw(canvas);
        }
        best.draw(canvas);
        canvas.restore();
    }
}
