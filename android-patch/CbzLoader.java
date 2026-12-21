package com.comicreader.app;

import android.graphics.*;
import android.net.Uri;
import android.provider.OpenableColumns;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.vision.text.TextRecognizer;
import java.io.*;
import java.util.*;
import java.util.zip.*;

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
                int b1 = is.read(), b2 = is.read();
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

    private static int naturalCompare(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i), cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int ni = i, nj = j;
                while (ni < a.length() && Character.isDigit(a.charAt(ni))) ni++;
                while (nj < b.length() && Character.isDigit(b.charAt(nj))) nj++;
                String na = a.substring(i, ni).replaceFirst("^0+", "");
                String nb = b.substring(j, nj).replaceFirst("^0+", "");
                if (na.length() != nb.length()) return na.length() - nb.length();
                int cmp = na.compareTo(nb);
                if (cmp != 0) return cmp;
                i = ni; j = nj;
            } else {
                if (ca != cb) return Character.compare(Character.toLowerCase(ca), Character.toLowerCase(cb));
                i++; j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    public static void translateZip(ComicReaderLayout L, Uri uri, TextRecognizer rec, Translator tr) throws Exception {
        File tmp = new File(L.getContext().getCacheDir(), "cbz_" + System.nanoTime() + ".cbz");
        try (InputStream is = L.getContext().getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(tmp)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) fos.write(buf, 0, n);
        }
        try (ZipFile zip = new ZipFile(tmp)) {
            List<ZipEntry> entries = new ArrayList<>();
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory() && isImageName(e.getName())) entries.add(e);
            }
            Collections.sort(entries, (a, b) -> naturalCompare(a.getName(), b.getName()));
            int total = entries.size(), idx = 0;
            for (ZipEntry e : entries) {
                idx++;
                final int cur = idx, tot = total;
                L.mainHandler.post(() -> L.statusBar.setText("CBZ: перевод " + cur + " / " + tot));
                byte[] bytes;
                try (InputStream eis = zip.getInputStream(e); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = eis.read(buf)) != -1) baos.write(buf, 0, n);
                    bytes = baos.toByteArray();
                }
                Bitmap bmp = decodeSampled(bytes, 2048);
                if (bmp == null) continue;
                Models.Page page = ComicTranslator.translatePage(bmp, rec, tr);
                L.mainHandler.post(() -> L.addPageToReader(page));
            }
        } finally {
            tmp.delete();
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
