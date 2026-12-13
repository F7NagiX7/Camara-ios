package com.caleb.camaraia;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Collections;

/** Real-ESRGAN (x4) por bloques; el resultado se entrega al doble de tamaño. */
final class Upscaler {
    interface Progress { void update(int done, int total); }
    private static final int CORE = 96, PAD = 8, SIZE = CORE + 2 * PAD, SCALE = 4, OUT = 2;

    static Bitmap run(Context context, Bitmap in, Progress progress) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream s = context.getAssets().open("modelo.onnx")) {
            byte[] buf = new byte[65536];
            for (int n; (n = s.read(buf)) > 0; ) bytes.write(buf, 0, n);
        }
        int w = in.getWidth(), h = in.getHeight();
        Bitmap result = Bitmap.createBitmap(w * OUT, h * OUT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(Math.min(4, Runtime.getRuntime().availableProcessors()));
            try (OrtSession session = env.createSession(bytes.toByteArray(), opts)) {
                int[] src = new int[SIZE * SIZE];
                int[] dst = new int[SIZE * SIZE * SCALE * SCALE];
                float[] data = new float[3 * SIZE * SIZE];
                int cols = (w + CORE - 1) / CORE, rows = (h + CORE - 1) / CORE, done = 0;
                for (int y = 0; y < h; y += CORE) {
                    for (int x = 0; x < w; x += CORE) {
                        for (int j = 0; j < SIZE; j++) {
                            int sy = Math.max(0, Math.min(h - 1, y + j - PAD));
                            for (int i = 0; i < SIZE; i++) {
                                int sx = Math.max(0, Math.min(w - 1, x + i - PAD));
                                src[j * SIZE + i] = in.getPixel(sx, sy);
                            }
                        }
                        for (int k = 0; k < src.length; k++) {
                            data[k] = ((src[k] >> 16) & 255) / 255f;
                            data[src.length + k] = ((src[k] >> 8) & 255) / 255f;
                            data[2 * src.length + k] = (src[k] & 255) / 255f;
                        }
                        try (OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(data),
                                new long[]{1, 3, SIZE, SIZE});
                             OrtSession.Result r = session.run(Collections.singletonMap("in", t))) {
                            FloatBuffer f = ((OnnxTensor) r.get(0)).getFloatBuffer();
                            int n = dst.length;
                            for (int k = 0; k < n; k++) {
                                dst[k] = 0xff000000 | (to255(f.get(k)) << 16)
                                        | (to255(f.get(n + k)) << 8) | to255(f.get(2 * n + k));
                            }
                        }
                        Bitmap tile = Bitmap.createBitmap(dst, SIZE * SCALE, SIZE * SCALE,
                                Bitmap.Config.ARGB_8888);
                        int cw = Math.min(CORE, w - x), ch = Math.min(CORE, h - y);
                        canvas.drawBitmap(tile,
                                new Rect(PAD * SCALE, PAD * SCALE, (PAD + cw) * SCALE, (PAD + ch) * SCALE),
                                new Rect(x * OUT, y * OUT, (x + cw) * OUT, (y + ch) * OUT), paint);
                        tile.recycle();
                        progress.update(++done, cols * rows);
                    }
                }
            }
        }
        return result;
    }

    private static int to255(float v) {
        return v <= 0 ? 0 : v >= 1 ? 255 : (int) (v * 255f + 0.5f);
    }
}
