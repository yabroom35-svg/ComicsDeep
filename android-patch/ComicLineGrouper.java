package com.comicreader.app;

import android.graphics.RectF;
import java.util.*;

public class ComicLineGrouper {

    public static class LineData {
        public RectF rect;
        public String text;
        public LineData(RectF r, String t) { rect = r; text = t; }
        public float h() { return rect.height(); }
        public float w() { return rect.width(); }
    }

    public static class Group {
        public RectF rect = new RectF();
        public List<LineData> lines = new ArrayList<>();
        public LineData last;
        public float sumH = 0f;

        public void add(LineData l) {
            if (lines.isEmpty()) rect.set(l.rect); else rect.union(l.rect);
            lines.add(l); last = l; sumH += l.h();
        }
        public float avgH() { return lines.isEmpty() ? 14f : sumH / lines.size(); }
    }

    public static int alnum(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (Character.isLetterOrDigit(s.charAt(i))) n++;
        return n;
    }

    public static void clamp(RectF r, int w, int h) {
        r.left = Math.max(0, r.left); r.top = Math.max(0, r.top);
        r.right = Math.min(w, r.right); r.bottom = Math.min(h, r.bottom);
    }

    public static List<Group> splitBlock(List<LineData> raw) {
        List<Group> res = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return res;
        Collections.sort(raw, (a, b) -> a.rect.top != b.rect.top
                ? Float.compare(a.rect.top, b.rect.top) : Float.compare(a.rect.left, b.rect.left));

        Group cur = null;
        for (LineData ln : raw) {
            if (cur == null) { cur = new Group(); cur.add(ln); continue; }
            LineData prev = cur.last;
            float avgH = cur.avgH();
            float dy = ln.rect.top - prev.rect.bottom;
            float ovX = Math.min(ln.rect.right, prev.rect.right) - Math.max(ln.rect.left, prev.rect.left);
            float minW = Math.min(ln.w(), prev.w());

            boolean newStack = dy > Math.max(avgH * 1.65f, 15f) && ovX < minW * 0.22f;
            boolean newSide = (ln.rect.left - prev.rect.right > Math.max(avgH * 2.6f, 20f)
                    || prev.rect.left - ln.rect.right > Math.max(avgH * 2.6f, 20f))
                    && Math.abs(dy) > avgH * 0.4f;
            boolean hugeGap = dy > Math.max(avgH * 2.6f, 28f);

            if (newStack || newSide || hugeGap) {
                res.add(cur);
                cur = new Group();
                cur.add(ln);
            } else {
                cur.add(ln);
            }
        }
        if (cur != null) res.add(cur);
        return res;
    }

    public static String joinText(Group g) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < g.lines.size(); i++) {
            String t = g.lines.get(i).text.trim();
            if (i > 0) {
                String prev = sb.toString();
                if (prev.endsWith("-")) {
                    sb.setLength(sb.length() - 1);
                } else {
                    sb.append(" ");
                }
            }
            sb.append(t);
        }
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    public static List<LineData> dedupe(List<LineData> lines) {
        List<LineData> out = new ArrayList<>();
        for (LineData ln : lines) {
            boolean dup = false;
            for (LineData e : out) {
                if (!RectF.intersects(e.rect, ln.rect)) continue;
                float ix = Math.min(e.rect.right, ln.rect.right) - Math.max(e.rect.left, ln.rect.left);
                float iy = Math.min(e.rect.bottom, ln.rect.bottom) - Math.max(e.rect.top, ln.rect.top);
                float inter = Math.max(0, ix) * Math.max(0, iy);
                float minA = Math.min(e.rect.width() * e.rect.height(), ln.rect.width() * ln.rect.height());
                if (inter > minA * 0.55f) { dup = true; break; }
            }
            if (!dup) out.add(ln);
        }
        return out;
    }
}
