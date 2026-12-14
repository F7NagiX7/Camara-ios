package com.caleb.camaraia;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import com.google.mlkit.vision.segmentation.SegmentationMask;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Desenfoca el fondo usando la máscara de persona. */
final class Portrait {
    static Bitmap apply(Bitmap in, SegmentationMask mask) {
        int w = in.getWidth(), h = in.getHeight();
        int mw = mask.getWidth(), mh = mask.getHeight();
        ByteBuffer buffer = mask.getBuffer();
        buffer.rewind();
        buffer.order(ByteOrder.nativeOrder());
        float[] confidence = new float[mw * mh];
        buffer.asFloatBuffer().get(confidence);

        // Fondo borroso: reducir y volver a ampliar en dos pasos
        Bitmap small = Bitmap.createScaledBitmap(in, Math.max(1, w / 8), Math.max(1, h / 8), true);
        Bitmap smaller = Bitmap.createScaledBitmap(small, Math.max(1, w / 16), Math.max(1, h / 16), true);
        Bitmap soft = Bitmap.createScaledBitmap(smaller, small.getWidth(), small.getHeight(), true);
        Bitmap result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(result).drawBitmap(soft, null, new Rect(0, 0, w, h),
                new Paint(Paint.FILTER_BITMAP_FLAG));

        int[] sharp = new int[w], blur = new int[w];
        for (int y = 0; y < h; y++) {
            in.getPixels(sharp, 0, w, 0, y, w, 1);
            result.getPixels(blur, 0, w, 0, y, w, 1);
            // Interpolación de la máscara para que el borde no salga escalonado
            float fy = Math.max(0, (y + 0.5f) * mh / h - 0.5f);
            int y0 = (int) fy, y1 = Math.min(mh - 1, y0 + 1);
            float ty = fy - y0;
            for (int x = 0; x < w; x++) {
                float fx = Math.max(0, (x + 0.5f) * mw / w - 0.5f);
                int x0 = (int) fx, x1 = Math.min(mw - 1, x0 + 1);
                float tx = fx - x0;
                float a = (confidence[y0 * mw + x0] * (1 - tx) + confidence[y0 * mw + x1] * tx) * (1 - ty)
                        + (confidence[y1 * mw + x0] * (1 - tx) + confidence[y1 * mw + x1] * tx) * ty;
                int s = sharp[x], b = blur[x];
                blur[x] = 0xff000000
                        | mix(s >> 16 & 255, b >> 16 & 255, a) << 16
                        | mix(s >> 8 & 255, b >> 8 & 255, a) << 8
                        | mix(s & 255, b & 255, a);
            }
            result.setPixels(blur, 0, w, 0, y, w, 1);
        }
        return result;
    }

    private static int mix(int front, int back, float a) {
        return (int) (front * a + back * (1 - a));
    }
}
