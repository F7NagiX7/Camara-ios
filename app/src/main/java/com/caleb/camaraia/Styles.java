package com.caleb.camaraia;

import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;

/** Nombres y colores de los estilos. */
final class Styles {
    static final String[] NAMES = {"ORIGINAL", "VÍVIDO", "VÍVIDO CÁLIDO", "VÍVIDO FRÍO",
            "DRAMÁTICO", "DRAMÁTICO CÁLIDO", "DRAMÁTICO FRÍO", "MONO", "PLATA", "NOIR"};

    // saturación, contraste y tono cálido/frío de cada estilo
    private static final float[][] VALUES = {{1, 1, 0}, {1.35f, 1.08f, 0}, {1.3f, 1.08f, 0.08f},
            {1.3f, 1.08f, -0.08f}, {0.85f, 1.3f, 0}, {0.85f, 1.3f, 0.09f}, {0.85f, 1.3f, -0.09f},
            {0, 1, 0}, {0, 0.85f, 0}, {0, 1.45f, 0}};

    static ColorMatrix matrix(int k) {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(VALUES[k][0]);
        float c = VALUES[k][1], t = 128 * (1 - c), warm = VALUES[k][2];
        m.postConcat(new ColorMatrix(new float[]{
                c * (1 + warm), 0, 0, 0, t,
                0, c, 0, 0, t,
                0, 0, c * (1 - warm), 0, t,
                0, 0, 0, 1, 0}));
        return m;
    }

    static Paint paint(int k) {
        Paint p = new Paint();
        if (k != 0) p.setColorFilter(new ColorMatrixColorFilter(matrix(k)));
        return p;
    }
}
