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

    public static class BubbleRegion {
        public boolean found = false;
        public RectF box = new RectF();
        public int[] pixels = null;
    }

    private static boolean closeColor(int c, int ref, int tol) {
        int d = Math.abs(Color.red(c) - Color.red(ref))
                + Math.abs(Color.green(c) - Color.green(ref))
                + Math.abs(Color.blue(c) - Color.blue(ref));
        return d <= tol;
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
        int sx = Math.max(1, (right - left) / 28);
        int sy = Math.max(1, (bottom - top) / 28);
        for (int x = left; x <= right; x += sx) {
            for (int y = top; y <= bottom; y += sy) {
                int c = bmp.getPixel(x, y);
                total++;
                int lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3;
                if (lum < 95) continue; // игнорируем тёмные буквы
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
            info.color = Color.BLACK;
            info.uniformity = 0f;
            info.contrast = 0f;
            return info;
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
                int lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3;
                if (lum < 85) continue;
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

    public static BubbleRegion findBubbleInterior(Bitmap out, RectF textRect, int bg, float avgH,
                                                  List<RectF> otherLines) {
        BubbleRegion res = new BubbleRegion();
        int W = out.getWidth(), H = out.getHeight();
        int maxR = (int) Math.min(230f, Math.max(75f, avgH * 4.2f));
        int wx1 = Math.max(0, (int) textRect.left - maxR);
        int wy1 = Math.max(0, (int) textRect.top - maxR);
        int wx2 = Math.min(W - 1, (int) textRect.right + maxR);
        int wy2 = Math.min(H - 1, (int) textRect.bottom + maxR);
        int ww = wx2 - wx1 + 1, wh = wy2 - wy1 + 1;
        if (ww <= 4 || wh <= 4) return res;

        boolean[] blocked = new boolean[ww * wh];
        for (RectF r : otherLines) {
            if (r == null) continue;
            int rx1 = Math.max(wx1, (int) r.left - 2);
            int ry1 = Math.max(wy1, (int) r.top - 2);
            int rx2 = Math.min(wx2, (int) r.right + 2);
            int ry2 = Math.min(wy2, (int) r.bottom + 2);
            for (int y = ry1; y <= ry2; y++) {
                for (int x = rx1; x <= rx2; x++) {
                    blocked[(y - wy1) * ww + (x - wx1)] = true;
                }
            }
        }

        int[] seeds = new int[]{
                (int) textRect.left - 3, (int) textRect.centerY(),
                (int) textRect.right + 3, (int) textRect.centerY(),
                (int) textRect.centerX(), (int) textRect.top - 3,
                (int) textRect.centerX(), (int) textRect.bottom + 3
        };

        boolean[] visited = new boolean[ww * wh];
        int[] queue = new int[ww * wh];
        int bestCount = 0;
        int[] bestPixels = null;
        RectF bestBox = null;

        for (int s = 0; s < seeds.length; s += 2) {
            int sx = Math.max(wx1 + 1, Math.min(wx2 - 1, seeds[s]));
            int sy = Math.max(wy1 + 1, Math.min(wy2 - 1, seeds[s + 1]));
            if (!isPassable(out, sx, sy, bg)) {
                // ищем ближайший проходимый пиксель вокруг seed
                boolean ok = false;
                for (int r = 2; r <= 10 && !ok; r += 2) {
                    for (int dy = -r; dy <= r && !ok; dy += 2) {
                        for (int dx = -r; dx <= r; dx += 2) {
                            int nx = sx + dx, ny = sy + dy;
                            if (nx > wx1 && nx < wx2 && ny > wy1 && ny < wy2 && isPassable(out, nx, ny, bg)) {
                                sx = nx; sy = ny; ok = true; break;
                            }
                        }
                    }
                }
                if (!ok) continue;
            }
            Arrays.fill(visited, false);
            int head = 0, tail = 0;
            int startIdx = (sy - wy1) * ww + (sx - wx1);
            visited[startIdx] = true;
            queue[tail++] = startIdx;
            int minX = sx, maxX = sx, minY = sy, maxY = sy;

            while (head < tail) {
                int idx = queue[head++];
                int lx = idx % ww, ly = idx / ww;
                int px = lx + wx1, py = ly + wy1;
                if (px < minX) minX = px;
                if (px > maxX) maxX = px;
                if (py < minY) minY = py;
                if (py > maxY) maxY = py;

                int[] dxs = {-1, 1, 0, 0};
                int[] dys = {0, 0, -1, 1};
                for (int k = 0; k < 4; k++) {
                    int nx = lx + dxs[k], ny = ly + dys[k];
                    if (nx < 0 || nx >= ww || ny < 0 || ny >= wh) continue;
                    int nidx = ny * ww + nx;
                    if (visited[nidx] || blocked[nidx]) continue;
                    if (!isPassable(out, nx + wx1, ny + wy1, bg)) continue;
                    visited[nidx] = true;
                    queue[tail++] = nidx;
                }
            }

            if (tail > bestCount) {
                bestCount = tail;
                bestPixels = new int[tail];
                for (int i = 0; i < tail; i++) {
                    int idx = queue[i];
                    int lx = idx % ww, ly = idx / ww;
                    int px = lx + wx1, py = ly + wy1;
                    bestPixels[i] = py * W + px;
                }
                bestBox = new RectF(minX, minY, maxX, maxY);
            }
        }

        if (bestPixels == null || bestBox == null) return res;

        float bw = bestBox.width(), bh = bestBox.height();
        float tw = Math.max(1f, textRect.width()), th = Math.max(1f, textRect.height());
        boolean reasonable = bw <= tw * 2.9f + 36f && bh <= th * 2.9f + 36f
                && bw * bh < W * H * 0.14f;
        if (!reasonable) return res;

        res.found = true;
        res.box = bestBox;
        res.pixels = bestPixels;
        return res;
    }

    private static boolean isPassable(Bitmap out, int x, int y, int bg) {
        if (x < 0 || y < 0 || x >= out.getWidth() || y >= out.getHeight()) return false;
        int c = out.getPixel(x, y);
        int lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3;
        if (lum < 95) return false;
        return closeColor(c, bg, 92);
    }

    public static void erasePixels(Bitmap out, int[] pixels, int bg) {
        if (pixels == null) return;
        int W = out.getWidth();
        for (int packed : pixels) {
            int y = packed / W;
            int x = packed % W;
            out.setPixel(x, y, bg);
        }
    }

    public static void eraseRect(Canvas canvas, RectF rect, int bgColor) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(bgColor);
        canvas.drawRoundRect(rect, 4f, 4f, p);
    }

    public static void drawBubble(Canvas canvas, RectF rect, String text, int bgColor, int textColor) {
        eraseRect(canvas, rect, bgColor);
        drawComicText(canvas, rect, text, textColor, rect.height() * 0.55f, 1, false, 8f);
    }

    public static void drawComicText(Canvas canvas, RectF rect, String text, int textColor,
                                     float origLineH, int alignType, boolean stroke, float minSz) {
        if (text == null || text.trim().isEmpty()) return;
        RectF clipBox = new RectF(rect);
        float maxW = Math.max(14f, rect.width() - 4f);
        float maxH = Math.max(10f, rect.height() - 3f);

        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTypeface(Models.comicFont());
        tp.setTextAlign(Paint.Align.LEFT);

        Layout.Alignment align = alignType == 0 ? Layout.Alignment.ALIGN_NORMAL
                : alignType == 2 ? Layout.Alignment.ALIGN_OPPOSITE
                : Layout.Alignment.ALIGN_CENTER;

        float cap = origLineH > 4f ? Math.min(28f, origLineH * 0.92f) : 22f;
        float start = Math.max(minSz, Math.min(cap, maxH * 0.9f));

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
        float ty;
        if (alignType == 0) ty = rect.top + 1f;
        else ty = rect.top + Math.max(0f, (rect.height() - Math.min(best.getHeight(), maxH)) / 2f);

        canvas.save();
        canvas.clipRect(clipBox);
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
