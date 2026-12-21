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
            info.uniformity = 1f;
            info.contrast = 1f;
            return info;
        }

        Map<Integer, int[]> clusters = new HashMap<>();
        int total = 0;
        int sx = Math.max(1, (right - left) / 28);
        int sy = Math.max(1, (bottom - top) / 28);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                int key = ((Color.red(c) >> 4) << 4) << 16
                        | ((Color.green(c) >> 4) << 4) << 8
                        | ((Color.blue(c) >> 4) << 4);
                int[] v = clusters.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; clusters.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
                total++;
            }
        }
        if (total == 0) { info.uniformity = 1f; info.contrast = 1f; return info; }

        int[] best = null;
        for (int[] v : clusters.values()) if (best == null || v[0] > best[0]) best = v;
        if (best == null) return info;

        info.color = Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
        info.uniformity = (float) best[0] / total;

        int diffCount = 0;
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                int d = Math.abs(Color.red(c) - Color.red(info.color))
                        + Math.abs(Color.green(c) - Color.green(info.color))
                        + Math.abs(Color.blue(c) - Color.blue(info.color));
                if (d > 135) diffCount++;
            }
        }
        info.contrast = (float) diffCount / total;
        return info;
    }

    public static int sampleRingBg(Bitmap bmp, RectF rect) {
        int x1 = Math.max(0, (int) rect.left - 6), y1 = Math.max(0, (int) rect.top - 6);
        int x2 = Math.min(bmp.getWidth() - 1, (int) rect.right + 6);
        int y2 = Math.min(bmp.getHeight() - 1, (int) rect.bottom + 6);
        Map<Integer, int[]> clusters = new HashMap<>();
        for (int y = y1; y <= y2; y += 2) {
            for (int x = x1; x <= x2; x += 2) {
                if (x >= rect.left - 1 && x <= rect.right + 1 && y >= rect.top - 1 && y <= rect.bottom + 1) continue;
                int c = bmp.getPixel(x, y);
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

    public static RectF expandUniform(Bitmap bmp, RectF src, int bg, int maxExpand) {
        RectF r = new RectF(src);
        int step = 2, done = 0;
        boolean up = true, down = true, left = true, right = true;
        while (done < maxExpand && (up || down || left || right)) {
            done += step;
            if (up) {
                int ny = (int) r.top - step;
                if (ny < 0 || !rowUniform(bmp, ny, (int) r.left, (int) r.right, bg)) up = false;
                else r.top = ny;
            }
            if (down) {
                int ny = (int) r.bottom + step;
                if (ny >= bmp.getHeight() || !rowUniform(bmp, ny, (int) r.left, (int) r.right, bg)) down = false;
                else r.bottom = ny;
            }
            if (left) {
                int nx = (int) r.left - step;
                if (nx < 0 || !colUniform(bmp, nx, (int) r.top, (int) r.bottom, bg)) left = false;
                else r.left = nx;
            }
            if (right) {
                int nx = (int) r.right + step;
                if (nx >= bmp.getWidth() || !colUniform(bmp, nx, (int) r.top, (int) r.bottom, bg)) right = false;
                else r.right = nx;
            }
        }
        r.intersect(0, 0, bmp.getWidth(), bmp.getHeight());
        return r;
    }

    private static boolean rowUniform(Bitmap bmp, int y, int x1, int x2, int bg) {
        if (y < 0 || y >= bmp.getHeight()) return false;
        x1 = Math.max(0, x1); x2 = Math.min(bmp.getWidth() - 1, x2);
        if (x2 <= x1) return false;
        int ok = 0, tot = 0;
        for (int x = x1; x <= x2; x += 2) {
            tot++;
            if (closeColor(bmp.getPixel(x, y), bg)) ok++;
        }
        return tot > 0 && (float) ok / tot >= 0.78f;
    }

    private static boolean colUniform(Bitmap bmp, int x, int y1, int y2, int bg) {
        if (x < 0 || x >= bmp.getWidth()) return false;
        y1 = Math.max(0, y1); y2 = Math.min(bmp.getHeight() - 1, y2);
        if (y2 <= y1) return false;
        int ok = 0, tot = 0;
        for (int y = y1; y <= y2; y += 2) {
            tot++;
            if (closeColor(bmp.getPixel(x, y), bg)) ok++;
        }
        return tot > 0 && (float) ok / tot >= 0.78f;
    }

    private static boolean closeColor(int c, int bg) {
        int d = Math.abs(Color.red(c) - Color.red(bg))
                + Math.abs(Color.green(c) - Color.green(bg))
                + Math.abs(Color.blue(c) - Color.blue(bg));
        return d <= 110;
    }

    public static void eraseRect(Canvas canvas, RectF rect, int bgColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bgColor);
        canvas.drawRoundRect(rect, 4f, 4f, p);
    }

    public static void drawBubble(Canvas canvas, RectF rect, String text, int bgColor, int textColor) {
        eraseRect(canvas, rect, bgColor);
        drawComicText(canvas, rect, text, textColor, rect.height() * 0.6f, 1, false);
    }

    public static void drawComicText(Canvas canvas, RectF rect, String text, int textColor,
                                     float origLineH, int alignType, boolean stroke) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(18f, rect.width() - 4f);
        float maxH = Math.max(12f, rect.height() - 3f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.LEFT);

        Layout.Alignment align = alignType == 0 ? Layout.Alignment.ALIGN_NORMAL
                : alignType == 2 ? Layout.Alignment.ALIGN_OPPOSITE
                : Layout.Alignment.ALIGN_CENTER;

        float cap = origLineH > 5f ? Math.min(30f, origLineH * 0.92f) : 24f;
        float start = Math.max(8f, Math.min(cap, maxH * 0.88f));

        StaticLayout best = null;
        for (float sz = start; sz >= 6.5f; sz -= 0.8f) {
            tp.setTextSize(sz);
            StaticLayout sl = new StaticLayout(text, tp, Math.max(1, (int) maxW), align, 1.0f, 0f, false);
            best = sl;
            if (sl.getHeight() <= maxH) break;
        }
        if (best == null) return;

        float tx = rect.left + 2f;
        float ty;
        if (alignType == 0) ty = rect.top + 2f;
        else ty = rect.top + (rect.height() - best.getHeight()) / 2f;
        if (ty < rect.top) ty = rect.top;

        canvas.save();
        canvas.translate(tx, ty);
        if (stroke) {
            TextPaint st = new TextPaint(tp);
            st.setStyle(Paint.Style.STROKE);
            st.setColor(Models.isLight(textColor) ? Color.BLACK : Color.WHITE);
            st.setStrokeWidth(Math.max(1.6f, tp.getTextSize() * 0.12f));
            st.setStrokeJoin(Paint.Join.ROUND);
            new StaticLayout(text, st, Math.max(1, (int) maxW), align, 1.0f, 0f, false).draw(canvas);
        }
        best.draw(canvas);
        canvas.restore();
    }
}
