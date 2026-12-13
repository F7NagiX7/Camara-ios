package com.caleb.camaraia;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;

/** Panorámica sencilla: une franjas mientras se gira de izquierda a derecha. */
final class Panorama {
    private static final int K = 8;
    private Bitmap out, previous;
    private int[] gray;
    private int x, y, width;

    /** Devuelve false cuando ya no cabe más. */
    boolean add(Bitmap frame) {
        int w = frame.getWidth(), h = frame.getHeight(), sw = w / K, sh = h / K;
        Bitmap small = Bitmap.createScaledBitmap(frame, sw, sh, true);
        int[] g = new int[sw * sh];
        small.getPixels(g, 0, sw, 0, 0, sw, sh);
        for (int i = 0; i < g.length; i++)
            g[i] = (Color.red(g[i]) + 2 * Color.green(g[i]) + Color.blue(g[i])) / 4;
        if (out == null) {
            out = Bitmap.createBitmap(w * 5, h, Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(frame, 0, 0, null);
            previous = frame;
            gray = g;
            width = w;
            return true;
        }
        if (w != previous.getWidth() || h != previous.getHeight()) return false;
        int bestX = 0, bestY = 0;
        float best = Float.MAX_VALUE;
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = 0; dx < sw / 2; dx++) {
                long sum = 0;
                int n = 0;
                for (int j = 4; j < sh - 4; j += 2)
                    for (int i = 0; i < sw - dx; i += 2, n++)
                        sum += Math.abs(gray[(j + dy) * sw + i + dx] - g[j * sw + i]);
                float score = sum / (float) n;
                if (score < best) {
                    best = score;
                    bestX = dx;
                    bestY = dy;
                }
            }
        }
        if (bestX < 2 || best > 30) return true; // sin avance o sin coincidencia
        int dx = bestX * K, c = w / 2;
        if (x + dx + w > out.getWidth()) return false;
        x += dx;
        y += bestY * K;
        new Canvas(out).drawBitmap(frame, new Rect(c - dx, 0, w, h),
                new Rect(x + c - dx, y, x + w, y + h), null);
        width = x + w;
        previous = frame;
        gray = g;
        return true;
    }

    Bitmap result() {
        return out == null ? null : Bitmap.createBitmap(out, 0, 0, width, out.getHeight());
    }
}
