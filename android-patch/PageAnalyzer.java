package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognizer;
import java.util.*;

public class PageAnalyzer {

    public static void analyze(Models.Page page, TextRecognizer rec, Translator tr) throws Exception {
        Bitmap orig = page.bitmap;
        if (orig == null) return;
        int W = orig.getWidth(), H = orig.getHeight();
        float sc = W < 1800 ? 1.5f : 1.0f;
        Bitmap ocr = sc > 1.01f
                ? Bitmap.createScaledBitmap(orig, Math.round(W * sc), Math.round(H * sc), true)
                : orig;
        int ow = ocr.getWidth(), oh = ocr.getHeight();

        List<Models.TextBlock> list = new ArrayList<>();
        Map<String, String> cache = new HashMap<>();
        int sliceH = 1500, overlap = 300, step = sliceH - overlap;

        for (int y0 = 0; y0 < oh; y0 += step) {
            int y1 = Math.min(oh, y0 + sliceH);
            int h = y1 - y0;
            if (h < 24) break;
            int accMin = y0 == 0 ? 0 : y0 + overlap / 2;
            int accMax = y1 >= oh ? oh : y1 - overlap / 2;

            Bitmap slice = Bitmap.createBitmap(ocr, 0, y0, ow, h);
            Text txt = Tasks.await(rec.process(InputImage.fromBitmap(slice, 0)));

            for (Text.TextBlock tb : txt.getTextBlocks()) {
                Rect bb = tb.getBoundingBox();
                if (bb == null) continue;
                float cy = y0 + (bb.top + bb.bottom) / 2f;
                if (cy < accMin || cy >= accMax) continue;

                String raw = tb.getText() == null ? "" : tb.getText().replace("\n", " ").trim();
                if (raw.length() < 2 || TextUtils.isCyrillic(raw)) continue;

                RectF r = new RectF(bb.left / sc, (bb.top + y0) / sc, bb.right / sc, (bb.bottom + y0) / sc);
                r.left = Math.max(0, r.left); r.top = Math.max(0, r.top);
                r.right = Math.min(W, r.right); r.bottom = Math.min(H, r.bottom);
                if (r.width() < 8 || r.height() < 8) continue;
                if (TextUtils.isJunk(raw, r, W, H)) continue;

                String trans = TextUtils.translate(raw, tr, cache);
                if (trans == null || trans.trim().isEmpty()) continue;

                Models.TextBlock blk = new Models.TextBlock();
                blk.rect = r;
                blk.original = TextUtils.cleanOcr(raw);
                blk.translated = trans;
                blk.bgColor = TextUtils.sampleBg(orig, r);

                boolean dup = false;
                for (Models.TextBlock e : list) {
                    if (!RectF.intersects(e.rect, blk.rect)) continue;
                    float ix = Math.min(e.rect.right, blk.rect.right) - Math.max(e.rect.left, blk.rect.left);
                    float iy = Math.min(e.rect.bottom, blk.rect.bottom) - Math.max(e.rect.top, blk.rect.top);
                    if (ix > 0 && iy > 0 && ix * iy > blk.rect.width() * blk.rect.height() * 0.4f) {
                        dup = true;
                        break;
                    }
                }
                if (!dup) list.add(blk);
            }
            if (y1 >= oh) break;
        }

        page.blocks = list;
        page.analyzed = true;
    }
}
