package com.caleb.camaraia;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Iconos dibujados, para que se vean iguales en cualquier celular. */
final class Icon extends View {
    static final int FLASH = 0, CHEVRON = 1, FLIP = 2, FILTERS = 3, LIVE = 4, TIMER = 5,
            EXPOSURE = 6, ASPECT = 7, PAUSE = 8;
    private final int type;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean off, on;

    Icon(Context context, int type) {
        super(context);
        this.type = type;
        off = type == FLASH || type == LIVE;
    }

    void state(boolean on, boolean off) {
        this.on = on;
        this.off = off;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()), u = s / 100f;
        c.translate((getWidth() - s) / 2, (getHeight() - s) / 2);
        p.setColor(on ? Color.rgb(255, 214, 10) : Color.WHITE);
        p.setStrokeWidth(5 * u);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        if (type == FLASH) {
            c.drawCircle(50 * u, 50 * u, 30 * u, p);
            path.moveTo(55 * u, 30 * u);
            path.lineTo(40 * u, 53 * u);
            path.lineTo(50 * u, 53 * u);
            path.lineTo(45 * u, 70 * u);
            path.lineTo(61 * u, 46 * u);
            path.lineTo(51 * u, 46 * u);
            path.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);
            p.setStrokeWidth(2 * u);
            c.drawPath(path, p);
            p.setStrokeWidth(5 * u);
            if (off) c.drawLine(25 * u, 22 * u, 75 * u, 78 * u, p);
        } else if (type == CHEVRON) {
            float a = on ? 43 : 57, b = on ? 57 : 43;
            path.moveTo(32 * u, a * u);
            path.lineTo(50 * u, b * u);
            path.lineTo(68 * u, a * u);
            c.drawPath(path, p);
        } else if (type == FLIP) {
            c.drawArc(29 * u, 29 * u, 71 * u, 71 * u, 200, 140, false, p);
            c.drawArc(29 * u, 29 * u, 71 * u, 71 * u, 20, 140, false, p);
            p.setStyle(Paint.Style.FILL);
            path.moveTo(62 * u, 41 * u);
            path.lineTo(77 * u, 39 * u);
            path.lineTo(70 * u, 52 * u);
            path.close();
            path.moveTo(38 * u, 59 * u);
            path.lineTo(23 * u, 61 * u);
            path.lineTo(30 * u, 48 * u);
            path.close();
            c.drawPath(path, p);
        } else if (type == LIVE) {
            c.drawCircle(50 * u, 50 * u, 8 * u, p);
            c.drawCircle(50 * u, 50 * u, 20 * u, p);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * i / 12;
                c.drawCircle(50 * u + 31 * u * (float) Math.cos(a),
                        50 * u + 31 * u * (float) Math.sin(a), 2 * u, p);
            }
            if (off) c.drawLine(24 * u, 24 * u, 76 * u, 76 * u, p);
        } else if (type == TIMER) {
            c.drawArc(24 * u, 24 * u, 76 * u, 76 * u, -90, 300, false, p);
            c.drawLine(50 * u, 50 * u, 37 * u, 37 * u, p);
        } else if (type == EXPOSURE) {
            c.drawLine(36 * u, 40 * u, 64 * u, 40 * u, p);
            c.drawLine(50 * u, 26 * u, 50 * u, 54 * u, p);
            c.drawLine(36 * u, 69 * u, 64 * u, 69 * u, p);
        } else if (type == ASPECT) {
            float[][] k = {{24, 30, 1, 1}, {76, 30, -1, 1}, {24, 70, 1, -1}, {76, 70, -1, -1}};
            for (float[] q : k) {
                c.drawLine(q[0] * u, q[1] * u, (q[0] + 12 * q[2]) * u, q[1] * u, p);
                c.drawLine(q[0] * u, q[1] * u, q[0] * u, (q[1] + 12 * q[3]) * u, p);
            }
        } else if (type == PAUSE) {
            p.setStrokeWidth(9 * u);
            c.drawLine(40 * u, 34 * u, 40 * u, 66 * u, p);
            c.drawLine(60 * u, 34 * u, 60 * u, 66 * u, p);
        } else {
            c.drawCircle(50 * u, 40 * u, 17 * u, p);
            c.drawCircle(40 * u, 58 * u, 17 * u, p);
            c.drawCircle(60 * u, 58 * u, 17 * u, p);
        }
    }
}
