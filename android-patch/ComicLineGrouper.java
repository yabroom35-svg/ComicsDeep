package com.comicreader.app;

import android.graphics.RectF;
import java.util.*;

public class ComicLineGrouper {

    public static class LineData {
        public RectF rect;
        public String text;
        public float height() { return rect.height(); }
        public float width() { return rect.width(); }
        public float centerX() { return rect.centerX(); }
        public LineData(RectF r, String t) { rect = r; text = t; }
    }

    public static class Group {
        public RectF rect = new RectF();
        public List<LineData> lines = new ArrayList<>();
        public LineData lastLine;
        public float minLeft = Float.MAX_VALUE, maxLeft = -Float.MAX_VALUE;
        public float minRight = Float.MAX_VALUE, maxRight = -Float.MAX_VALUE;
        public float sumH = 0f, sumW = 0f;

        public void add(LineData l) {
            if (lines.isEmpty()) rect.set(l.rect); else rect.union(l.rect);
            lines.add(l);
            lastLine = l;
            sumH += l.rect.height();
            sumW += l.rect.width();
            minLeft = Math.min(minLeft, l.rect.left);
            maxLeft = Math.max(maxLeft, l.rect.left);
            minRight = Math.min(minRight, l.rect.right);
            maxRight = Math.max(maxRight, l.rect.right);
        }
        public float avgH() { return lines.isEmpty() ? 16f : sumH / lines.size(); }
        public float avgW() { return lines.isEmpty() ? 80f : sumW / lines.size(); }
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

    public static int detectAlign(Group g) {
        if (g.lines.size() < 2) return 1;
        float avgH = g.avgH();
        float leftVar = g.maxLeft - g.minLeft;
        float rightVar = g.maxRight - g.minRight;
        if (leftVar < avgH * 0.35f && rightVar > avgH * 0.55f) return 0;
        if (rightVar < avgH * 0.35f && leftVar > avgH * 0.55f) return 2;
        return 1;
    }

    public static boolean canJoin(Group g, LineData ln) {
        LineData prev = g.lastLine;
        if (prev == null) return false;
        float avgH = g.avgH();
        float minH = Math.min(ln.height(), prev.height());
        float maxH = Math.max(ln.height(), prev.height());
        if (maxH / Math.max(1f, minH) > 1.4f) return false;

        float dy = ln.rect.top - prev.rect.bottom;
        if (dy < -minH * 0.35f || dy > Math.max(avgH * 1.15f, 12f)) return false;

        float ovX = Math.min(ln.rect.right, prev.rect.right) - Math.max(ln.rect.left, prev.rect.left);
        float minW = Math.min(ln.width(), prev.width());
        float maxW = Math.max(ln.width(), prev.width());

        if (dy < -minH * 0.4f && ovX <= 0) return false;
        if (ovX >= minW * 0.45f) {
            if (maxW / Math.max(1f, minW) > 2.2f && ovX < minW * 0.65f) return false;
            return true;
        }
        boolean centered = Math.abs(ln.centerX() - prev.centerX()) <= maxW * 0.36f && ovX >= -minW * 0.15f;
        boolean leftAligned = Math.abs(ln.rect.left - g.minLeft) <= avgH * 0.55f && ovX > 0;
        boolean rightAligned = Math.abs(ln.rect.right - g.maxRight) <= avgH * 0.55f && ovX > 0;
        return centered || leftAligned || rightAligned;
    }

    public static List<Group> groupLines(List<LineData> rawLines) {
        Collections.sort(rawLines, (a, b) -> a.rect.top != b.rect.top
                ? Float.compare(a.rect.top, b.rect.top) : Float.compare(a.rect.left, b.rect.left));
        List<Group> groups = new ArrayList<>();
        for (LineData ln : rawLines) {
            Group target = null;
            for (int i = groups.size() - 1; i >= 0; i--) {
                Group g = groups.get(i);
                if (ln.rect.top - g.rect.bottom > 90f) break;
                if (canJoin(g, ln)) { target = g; break; }
            }
            if (target != null) target.add(ln);
            else { Group g = new Group(); g.add(ln); groups.add(g); }
        }
        return groups;
    }
}
