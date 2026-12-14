package com.caleb.camaraia;

import android.content.ContentResolver;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.net.Uri;

import java.io.IOException;

/** Decodificación y estilos a la mayor resolución que permita la memoria. */
final class PhotoProcessor {
    static Bitmap decode(ContentResolver resolver, Uri uri, int max) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri), (decoder, info, src) -> {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setMutableRequired(true);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            float s = Math.min(1f, max / (float) Math.max(w, h));
            decoder.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
        });
    }

    /** Aplica el estilo sobre el mismo bitmap, por franjas, para no duplicar la memoria. */
    static void applyStyle(Bitmap image, int style) {
        if (style == 0) return;
        int w = image.getWidth(), h = image.getHeight(), band = 256;
        Bitmap strip = Bitmap.createBitmap(w, band, Bitmap.Config.ARGB_8888);
        Bitmap styled = Bitmap.createBitmap(w, band, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(styled);
        Paint paint = Styles.paint(style);
        int[] pixels = new int[w * band];
        for (int y = 0; y < h; y += band) {
            int rows = Math.min(band, h - y);
            image.getPixels(pixels, 0, w, 0, y, w, rows);
            strip.setPixels(pixels, 0, w, 0, 0, w, rows);
            canvas.drawBitmap(strip, 0, 0, paint);
            styled.getPixels(pixels, 0, w, 0, 0, w, rows);
            image.setPixels(pixels, 0, w, 0, y, w, rows);
        }
        strip.recycle();
        styled.recycle();
    }
}
