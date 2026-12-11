package io.longtail.seeker;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.File;

final class QrPhoto {
    static String decode(File photo) throws Exception {
        if (!photo.isFile() || photo.length() == 0 || photo.length() > 30_000_000)
            throw new IllegalArgumentException("Missing or oversized camera photo.");
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(photo.getPath(), b);
        if (b.outWidth < 1 || b.outHeight < 1) throw new IllegalArgumentException("Not a photo.");
        b.inJustDecodeBounds = false;
        b.inSampleSize = 1;
        while (Math.max(b.outWidth, b.outHeight) / b.inSampleSize > 1800) b.inSampleSize *= 2;
        Bitmap bitmap = BitmapFactory.decodeFile(photo.getPath(), b);
        if (bitmap == null) throw new IllegalArgumentException("No image.");
        int w = bitmap.getWidth(), h = bitmap.getHeight();
        int[] pixels = new int[w * h];
        try { bitmap.getPixels(pixels, 0, w, 0, 0, w, h); }
        finally { bitmap.recycle(); }
        return QrText.decode(w, h, pixels);
    }
}
