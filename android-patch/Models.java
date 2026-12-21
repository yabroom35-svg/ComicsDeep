package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.util.ArrayList;
import java.util.List;

public class Models {
    public static class Bubble {
        public RectF rect;
        public String translatedText;
        public int bgColor;
        public int textColor;
    }

    public static class Page {
        public Bitmap bitmap;
        public List<Bubble> bubbles = new ArrayList<>();
    }

    public interface SummaryCallback {
        void onDone(String text, boolean isError);
    }

    public static Typeface comicFont() {
        return Typeface.create("casual", Typeface.BOLD);
    }

    public static boolean isLight(int color) {
        double lum = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
        return lum > 135;
    }
}
