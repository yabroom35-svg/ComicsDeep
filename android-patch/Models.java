package com.comicreader.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.List;

public class Models {
    private static Typeface COMIC;
    public static boolean ONLINE_TRANSLATE = true;

    public static void initFont(Context ctx) {
        if (COMIC != null) return;
        try {
            COMIC = Typeface.createFromAsset(ctx.getAssets(), "comic_font.ttf");
        } catch (Exception e) {
            COMIC = Typeface.create("sans-serif-condensed", Typeface.BOLD);
        }
    }

    public static Typeface comicFont() {
        return COMIC != null ? COMIC : Typeface.create("sans-serif-condensed", Typeface.BOLD);
    }

    public static boolean isLight(int color) {
        double lum = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
        return lum > 135;
    }

    public static class TextBlock {
        public RectF rect = new RectF();
        public String original = "";
        public String translated = "";
        public int bgColor = Color.WHITE;
    }

    public static class Page {
        public Bitmap bitmap;
        public List<TextBlock> blocks = new ArrayList<>();
        public boolean analyzed = false;
    }

    public interface SummaryCallback {
        void onDone(String text, boolean isError);
    }
}
