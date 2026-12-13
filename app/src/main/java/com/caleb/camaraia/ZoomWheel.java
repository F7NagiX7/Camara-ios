package com.caleb.camaraia;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Rueda de zoom en arco, como la del iPhone. */
final class ZoomWheel extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float ratio = 1, min = 1, max = 8;

    ZoomWheel(Context context) {
        super(context);
    }

    void set(float ratio, float min, float max) {
        this.ratio = ratio;
        this.min = min;
        this.max = max;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density;
        float cx = getWidth() / 2f, radius = getWidth() * 0.75f, cy = radius + 4 * d;
        p.setColor(0xb3000000);
        c.drawCircle(cx, cy, radius, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(13 * d);
        // Escala logarítmica: la marca actual queda arriba al centro
        for (float z = min; z <= max + 0.01f; z *= 1.0718f) {
            float angle = (float) (Math.log(z / ratio) * 40);
            if (Math.abs(angle) > 42) continue;
            c.save();
            c.rotate(angle, cx, cy);
            p.setColor(0x99ffffff);
            p.setStrokeWidth(d);
            c.drawLine(cx, 14 * d, cx, 24 * d, p);
            c.restore();
        }
        for (float z : new float[]{min, 1, 2, 4, 8}) {
            float angle = (float) (Math.log(z / ratio) * 40);
            if (z < min || z > max || Math.abs(angle) > 40 || Math.abs(angle) < 9) continue;
            c.save();
            c.rotate(angle, cx, cy);
            p.setColor(Color.WHITE);
            c.drawText(label(z), cx, 42 * d, p);
            c.restore();
        }
        p.setColor(Color.rgb(255, 214, 10));
        p.setStrokeWidth(2 * d);
        c.drawLine(cx, 8 * d, cx, 26 * d, p);
        c.drawText(label(ratio) + "×", cx, 46 * d, p);
    }

    static String label(float z) {
        float r = Math.round(z * 10) / 10f;
        return r == (int) r ? String.valueOf((int) r) : String.valueOf(r).replace('.', ',');
    }
}
