package com.comicreader.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.text.TextRecognizer;

import java.io.*;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class CbzLoader {

    private static String name(ComicReaderLayout L, Uri uri) {
        try (android.database.Cursor c = L.getContext().getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String s = c.getString(idx);
                    if (s != null) return s;
                }
            }
        } catch (Exception e) { }
        return "";
    }

    public static boolean isZip(ComicReaderLayout L, Uri uri) {
        String n = name(L, uri).toLowerCase(Locale.ROOT);
        if (n.endsWith(".cbz") || n.endsWith(".zip")) return true;
        String mime = L.getContext().getContentResolver().getType(uri);
        if (mime != null) {
            mime = mime.toLowerCase(Locale.ROOT);
            if (mime.contains("zip") || mime.contains("cbz") || mime.contains("comic")) return true;
        }
        try (InputStream is = L.getContext().getContentResolver().openInputStream(uri)) {
            if (is != null) {
                int b1 = is.read();
                int b2 = is.read();
                return b1 == 'P' && b2 == 'K';
            }
        } catch (Exception e) { }
        return false;
    }

    private static boolean isImageName(String n) {
        if (n == null) return false;
        n = n.toLowerCase(Locale.ROOT);
        if (n.startsWith("__macosx/") || n.contains("/.")) return false;
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png")
                || n.endsWith(".webp") || n.endsWith(".bmp") || n.endsWith(".gif");
    }

    public static void translateZip(ComicReaderLayout L, Uri uri, TextRecognizer rec, Translator tr) throws Exception {
        try (InputStream is = L.getContext().getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(new BufferedInputStream(is))) {
            ZipEntry entry;
            int pageNum = 0;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                String ename = entry.getName();
                if (entry.isDirectory() || !isImageName(ename)) continue;
                pageNum++;
                final int cur = pageNum;
                L.mainHandler.post(() -> L.statusBar.setText("CBZ: перевод страницы " + cur + "..."));

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                int n;
                while ((n = zis.read(buf)) != -1) baos.write(buf, 0, n);
                byte[] bytes = baos.toByteArray();

                Bitmap bmp = decodeSampled(bytes, 1500);
                if (bmp == null) continue;
                Models.Page page = ComicTranslator.translatePage(bmp, rec, tr);
                L.mainHandler.post(() -> L.addPageToReader(page));
            }
        }
    }

    public static Bitmap decodeSampled(byte[] bytes, int maxDim) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        int sample = 1;
        while (o.outWidth / sample > maxDim || o.outHeight / sample > maxDim) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o2);
    }
}
