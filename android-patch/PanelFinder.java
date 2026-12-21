package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;

public class PanelFinder {
    private static final int WHITE_T = 225;

    private static boolean isWhite(int c) {
        return Color.red(c) >= WHITE_T && Color.green(c) >= WHITE_T && Color.blue(c) >= WHITE_T;
    }

    private static boolean rowGutter(Bitmap bmp, int y, int x1, int x2) {
        if (y < 0 || y >= bmp.getHeight()) return false;
        x1 = Math.max(0, x1);
        x2 = Math.min(bmp.getWidth() - 1, x2);
        if (x2 - x1 < 20) return false;
        int tot = 0, wh = 0;
        int step = Math.max(3, (x2 - x1) / 40);
        for (int x = x1; x <= x2; x += step) {
            tot++;
            if (isWhite(bmp.getPixel(x, y))) wh++;
        }
        return tot > 0 && (float) wh / tot >= 0.88f;
    }

    private static boolean colGutter(Bitmap bmp, int x, int y1, int y2) {
        if (x < 0 || x >= bmp.getWidth()) return false;
        y1 = Math.max(0, y1);
        y2 = Math.min(bmp.getHeight() - 1, y2);
        if (y2 - y1 < 20) return false;
        int tot = 0, wh = 0;
        int step = Math.max(3, (y2 - y1) / 40);
        for (int y = y1; y <= y2; y += step) {
            tot++;
            if (isWhite(bmp.getPixel(x, y))) wh++;
        }
        return tot > 0 && (float) wh / tot >= 0.88f;
    }

    public static RectF findPanelRect(Bitmap bmp, RectF seed) {
        int W = bmp.getWidth(), H = bmp.getHeight();
        RectF s = new RectF(seed);
        if (s.width() < 4) s.right = s.left + 4;
        if (s.height() < 4) s.bottom = s.top + 4;
        s.left = Math.max(0, s.left);
        s.top = Math.max(0, s.top);
        s.right = Math.min(W, s.right);
        s.bottom = Math.min(H, s.bottom);

        int maxUp = (int) Math.min(H * 0.55f, Math.max(s.height() * 4.5f, 420f));
        int maxDown = maxUp;
        int xL = Math.max(0, (int) s.left - Math.max((int) s.width() * 2, 280));
        int xR = Math.min(W - 1, (int) s.right + Math.max((int) s.width() * 2, 280));

        int top = -1;
        int streak = 0, firstWhiteY = -1;
        int yStartUp = Math.max(0, (int) s.top - 2);
        int minY = Math.max(0, yStartUp - maxUp);
        for (int y = yStartUp; y >= minY; y--) {
            if (rowGutter(bmp, y, xL, xR)) {
                if (streak == 0) firstWhiteY = y;
                streak++;
                if (streak >= 4) { top = firstWhiteY + 1; break; }
            } else streak = 0;
        }
        if (top < 0) top = Math.max(0, (int) s.top - Math.max((int) s.height() * 2, 140));

        int bottom = -1;
        streak = 0; firstWhiteY = -1;
        int yStartDown = Math.min(H - 1, (int) s.bottom + 2);
        int maxY = Math.min(H - 1, yStartDown + maxDown);
        for (int y = yStartDown; y <= maxY; y++) {
            if (rowGutter(bmp, y, xL, xR)) {
                if (streak == 0) firstWhiteY = y;
                streak++;
                if (streak >= 4) { bottom = firstWhiteY - 1; break; }
            } else streak = 0;
        }
        if (bottom < 0) bottom = Math.min(H - 1, (int) s.bottom + Math.max((int) s.height() * 2, 140));
        if (bottom <= top) {
            top = Math.max(0, (int) s.top - 120);
            bottom = Math.min(H, (int) s.bottom + 120);
        }

        int maxLeft = (int) Math.min(W * 0.6f, Math.max(s.width() * 4f, 420f));
        int maxRight = maxLeft;
        int left = -1;
        streak = 0; int firstWhiteX = -1;
        int xStartLeft = Math.max(0, (int) s.left - 2);
        int minX = Math.max(0, xStartLeft - maxLeft);
        for (int x = xStartLeft; x >= minX; x--) {
            if (colGutter(bmp, x, top, bottom)) {
                if (streak == 0) firstWhiteX = x;
                streak++;
                if (streak >= 4) { left = firstWhiteX + 1; break; }
            } else streak = 0;
        }
        if (left < 0) {
            int fallback = Math.max(140, (int) (s.width() * 1.5f));
            left = Math.max(0, (int) s.left - fallback);
        }

        int right = -1;
        streak = 0; firstWhiteX = -1;
        int xStartRight = Math.min(W - 1, (int) s.right + 2);
        int maxX = Math.min(W - 1, xStartRight + maxRight);
        for (int x = xStartRight; x <= maxX; x++) {
            if (colGutter(bmp, x, top, bottom)) {
                if (streak == 0) firstWhiteX = x;
                streak++;
                if (streak >= 4) { right = firstWhiteX - 1; break; }
            } else streak = 0;
        }
        if (right < 0) {
            int fallback = Math.max(140, (int) (s.width() * 1.5f));
            right = Math.min(W - 1, (int) s.right + fallback);
        }
        if (right <= left) {
            left = Math.max(0, (int) s.left - 120);
            right = Math.min(W, (int) s.right + 120);
        }

        if (bottom - top < 60) { top = Math.max(0, top - 80); bottom = Math.min(H, bottom + 80); }
        if (right - left < 60) { left = Math.max(0, left - 80); right = Math.min(W, right + 80); }

        RectF res = new RectF(left, top, right, bottom);
        res.intersect(0, 0, W, H);
        if (res.width() < 30 || res.height() < 30) {
            res.set(Math.max(0, s.left - 120), Math.max(0, s.top - 120),
                    Math.min(W, s.right + 120), Math.min(H, s.bottom + 120));
        }
        return res;
    }
}
