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

    public static class Interior {
        public boolean found = false;
        public RectF box = new RectF();
        public int[] pixels = null;
    }

    public static boolean isWhiteish(int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return r >= 228 && g >= 228 && b >= 228;
    }

    private static boolean closeColor(int c, int bg, int tol) {
        return Math.abs(Color.red(c) - Color.red(bg))
                + Math.abs(Color.green(c) - Color.green(bg))
                + Math.abs(Color.blue(c) - Color.blue(bg)) <= tol;
    }

    public static BgInfo analyzeBg(Bitmap bmp, RectF rect) {
        BgInfo info = new BgInfo();
        int left = Math.max(0, (int) rect.left), top = Math.max(0, (int) rect.top);
        int right = Math.min(bmp.getWidth() - 1, (int) rect.right);
        int bottom = Math.min(bmp.getHeight() - 1, (int) rect.bottom);
        if (right <= left || bottom <= top) { info.uniformity = 1f; info.contrast = 1f; return info; }

        Map<Integer, int[]> map = new HashMap<>();
        int total = 0, lightCnt = 0;
        int sx = Math.max(1, (right - left) / 22), sy = Math.max(1, (bottom - top) / 22);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                total++;
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 85) continue;
                lightCnt++;
                int key = ((Color.red(c) >> 4) << 4) << 16 | ((Color.green(c) >> 4) << 4) << 8 | ((Color.blue(c) >> 4) << 4);
                int[] v = map.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; map.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        if (total == 0) { info.uniformity = 1f; info.contrast = 1f; return info; }
        int[] best = null;
        for (int[] v : map.values()) if (best == null || v[0] > best[0]) best = v;
        if (best == null || best[0] == 0) { info.color = Color.BLACK; info.uniformity = 0f; info.contrast = 0f; return info; }
        info.color = Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
        info.uniformity = lightCnt > 0 ? (float) best[0] / lightCnt : 0f;
        info.contrast = 1f - (float) lightCnt / total;
        return info;
    }

    public static int sampleRingBg(Bitmap bmp, RectF rect) {
        int x1 = Math.max(0, (int) rect.left - 7), y1 = Math.max(0, (int) rect.top - 7);
        int x2 = Math.min(bmp.getWidth() - 1, (int) rect.right + 7), y2 = Math.min(bmp.getHeight() - 1, (int) rect.bottom + 7);
        Map<Integer, int[]> map = new HashMap<>();
        for (int y = y1; y <= y2; y += 2) {
            for (int x = x1; x <= x2; x += 2) {
                if (rect.contains(x, y)) continue;
                int c = bmp.getPixel(x, y);
                if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 80) continue;
                int key = ((Color.red(c) >> 4) << 4) << 16 | ((Color.green(c) >> 4) << 4) << 8 | ((Color.blue(c) >> 4) << 4);
                int[] v = map.get(key);
                if (v == null) { v = new int[]{0, 0, 0, 0}; map.put(key, v); }
                v[0]++; v[1] += Color.red(c); v[2] += Color.green(c); v[3] += Color.blue(c);
            }
        }
        int[] best = null;
        for (int[] v : map.values()) if (best == null || v[0] > best[0]) best = v;
        return (best == null || best[0] == 0) ? Color.WHITE : Color.rgb(best[1] / best[0], best[2] / best[0], best[3] / best[0]);
    }

    private static boolean passable(Bitmap out, int x, int y, int bg, RectF textPad) {
        if (x < 0 || y < 0 || x >= out.getWidth() || y >= out.getHeight()) return false;
        if (textPad.contains(x, y)) return true;
        int c = out.getPixel(x, y);
        if ((Color.red(c) + Color.green(c) + Color.blue(c)) / 3 < 82) return false;
        return closeColor(c, bg, 95);
    }

    public static Interior findInterior(Bitmap out, RectF textRect, int bg, float avgH, List<RectF> obstacles) {
        Interior res = new Interior();
        int W = out.getWidth(), H = out.getHeight();
        int maxR = (int) Math.min(230f, Math.max(70f, avgH * 4.5f));
        int wx1 = Math.max(0, (int) textRect.left - maxR), wy1 = Math.max(0, (int) textRect.top - maxR);
        int wx2 = Math.min(W - 1, (int) textRect.right + maxR), wy2 = Math.min(H - 1, (int) textRect.bottom + maxR);
        int ww = wx2 - wx1 + 1, wh = wy2 - wy1 + 1;
        if (ww <= 4 || wh <= 4) return res;

        boolean[] blocked = new boolean[ww * wh];
        if (obstacles != null) {
            for (RectF r : obstacles) {
                if (r == null) continue;
                int rx1 = Math.max(wx1, (int) r.left - 2), ry1 = Math.max(wy1, (int) r.top - 2);
                int rx2 = Math.min(wx2, (int) r.right + 2), ry2 = Math.min(wy2, (int) r.bottom + 2);
                for (int y = ry1; y <= ry2; y++) for (int x = rx1; x <= rx2; x++) blocked[(y - wy1) * ww + (x - wx1)] = true;
            }
        }
        RectF textPad = new RectF(textRect); textPad.inset(-4f, -4f);
        int[] seeds = {
                (int) textRect.left - 2, (int) textRect.centerY(), (int) textRect.right + 2, (int) textRect.centerY(),
                (int) textRect.centerX(), (int) textRect.top - 2, (int) textRect.centerX(), (int) textRect.bottom + 2,
                (int) textRect.left + 2, (int) textRect.top + 2, (int) textRect.right - 2, (int) textRect.bottom - 2
        };
        boolean[] vis = new boolean[ww * wh];
        int[] q = new int[ww * wh];
        int bestCount = 0; int[] bestPx = null; RectF bestBox = null;

        for (int s = 0; s < seeds.length; s += 2) {
            int sx = Math.max(wx1 + 1, Math.min(wx2 - 1, seeds[s]));
            int sy = Math.max(wy1 + 1, Math.min(wy2 - 1, seeds[s + 1]));
            if (!passable(out, sx, sy, bg, textPad)) {
                boolean ok = false;
                for (int r = 2; r <= 12 && !ok; r += 2)
                    for (int dy = -r; dy <= r && !ok; dy += 2)
                        for (int dx = -r; dx <= r; dx += 2) {
                            int nx = sx + dx, ny = sy + dy;
                            if (nx > wx1 && nx < wx2 && ny > wy1 && ny < wy2 && passable(out, nx, ny, bg, textPad)) { sx = nx; sy = ny; ok = true; break; }
                        }
                if (!ok) continue;
            }
            Arrays.fill(vis, false);
            int head = 0, tail = 0;
            int start = (sy - wy1) * ww + (sx - wx1);
            vis[start] = true; q[tail++] = start;
            int minX = sx, maxX = sx, minY = sy, maxY = sy;
            while (head < tail) {
                int idx = q[head++], lx = idx % ww, ly = idx / ww;
                int px = lx + wx1, py = ly + wy1;
                if (px < minX) minX = px; if (px > maxX) maxX = px;
                if (py < minY) minY = py; if (py > maxY) maxY = py;
                int[] dxs = {-1, 1, 0, 0}, dys = {0, 0, -1, 1};
                for (int k = 0; k < 4; k++) {
                    int nx = lx + dxs[k], ny = ly + dys[k];
                    if (nx < 0 || nx >= ww || ny < 0 || ny >= wh) continue;
                    int nidx = ny * ww + nx;
                    if (vis[nidx] || blocked[nidx] || !passable(out, nx + wx1, ny + wy1, bg, textPad)) continue;
                    vis[nidx] = true; q[tail++] = nidx;
                }
            }
            if (tail > bestCount) {
                bestCount = tail;
                bestPx = new int[tail];
                for (int i = 0; i < tail; i++) {
                    int idx = q[i], lx = idx % ww, ly = idx / ww;
                    bestPx[i] = (ly + wy1) * W + (lx + wx1);
                }
                bestBox = new RectF(minX, minY, maxX, maxY);
            }
        }
        if (bestPx == null || bestBox == null) return res;
        float bw = bestBox.width(), bh = bestBox.height();
        if (bw < textRect.width() * 0.65f || bh < textRect.height() * 0.75f) return res;
        if (bw > W * 0.58f && bh > H * 0.45f) return res;
        if (bw * bh > W * H * 0.14f) return res;
        res.found = true; res.box = bestBox; res.pixels = bestPx;
        return res;
    }

    public static void erasePixels(Bitmap out, int[] pixels, int bg) {
        if (pixels == null) return;
        int W = out.getWidth();
        for (int p : pixels) out.setPixel(p % W, p / W, bg);
    }

    public static void eraseRect(Canvas canvas, RectF rect, int bg) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bg);
        canvas.drawRect(rect, p);
    }

    public static void drawText(Canvas canvas, RectF rect, String text, int color, int alignType,
                                float origH, boolean stroke, float minSz) {
        if (text == null || text.trim().isEmpty()) return;
        float maxW = Math.max(16f, rect.width() - 4f);
        float maxH = Math.max(10f, rect.height() - 2f);
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(color);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.LEFT);
        Layout.Alignment la = alignType == 0 ? Layout.Alignment.ALIGN_NORMAL
                : alignType == 2 ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_CENTER;

        float cap = origH > 4f ? Math.min(26f, origH * 0.92f) : 20f;
        float start = Math.max(minSz, Math.min(cap, maxH * 0.85f));
        StaticLayout best = null;
        for (float sz = start; sz >= minSz; sz -= 0.7f) {
            tp.setTextSize(sz);
            StaticLayout sl = new StaticLayout(text, tp, Math.max(1, (int) maxW), la, 0.96f, 0f, false);
            best = sl;
            if (sl.getHeight() <= maxH) break;
        }
        if (best == null) {
            tp.setTextSize(minSz);
            best = new StaticLayout(text, tp, Math.max(1, (int) maxW), la, 0.96f, 0f, false);
        }
        float tx = rect.left + 2f;
        float ty = alignType == 0 ? rect.top + 1f
                : rect.top + Math.max(0f, (rect.height() - Math.min(best.getHeight(), maxH)) / 2f);
        canvas.save();
        canvas.clipRect(rect);
        canvas.translate(tx, ty);
        if (stroke) {
            TextPaint st = new TextPaint(tp);
            st.setStyle(Paint.Style.STROKE);
            st.setColor(Models.isLight(color) ? Color.BLACK : Color.WHITE);
            st.setStrokeWidth(Math.max(1.5f, tp.getTextSize() * 0.11f));
            st.setStrokeJoin(Paint.Join.ROUND);
            new StaticLayout(text, st, Math.max(1, (int) maxW), la, 0.96f, 0f, false).draw(canvas);
        }
        best.draw(canvas);
        canvas.restore();
    }
}
