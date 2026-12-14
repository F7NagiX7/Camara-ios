package com.caleb.camaraia;

import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Size;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.camera2.interop.Camera2Interop;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Pruebas de las fases 2.0 y 2.1. No cambia nada de la cámara principal. */
public class LabActivity extends ComponentActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService analysis = Executors.newSingleThreadExecutor();
    private final StringBuilder report = new StringBuilder();
    private PreviewView preview;
    private TextView log;
    private Button compare, yuv;
    private ProcessCameraProvider provider;
    private CameraCharacteristics back;
    private Benchmark bench;
    private volatile TotalCaptureResult lastStill, lastAny;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        bench = new Benchmark(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        preview = new PreviewView(this);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        root.addView(preview, new LinearLayout.LayoutParams(-1, 0, 2));
        LinearLayout buttons = new LinearLayout(this);
        compare = button(buttons, "Comparar A–E");
        yuv = button(buttons, "Medir YUV");
        Button copy = button(buttons, "Copiar");
        root.addView(buttons);
        log = new TextView(this);
        log.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(log);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        compare.setOnClickListener(v -> {
            setRunning(true);
            add("\n=== COMPARACIÓN (apoya el teléfono, escena quieta) ===");
            variant(0, System.currentTimeMillis() / 1000);
        });
        yuv.setOnClickListener(v -> measureYuv());
        copy.setOnClickListener(v -> ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("Laboratorio", report.toString())));
        setRunning(true);

        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                provider = future.get();
                CameraManager manager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                for (String id : manager.getCameraIdList()) {
                    CameraCharacteristics c = manager.getCameraCharacteristics(id);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    if (back == null && facing != null
                            && facing == CameraMetadata.LENS_FACING_BACK) back = c;
                }
                showPreviewOnly();
                setRunning(back == null);
                add("Laboratorio listo (cámara trasera). Android " + android.os.Build.VERSION.RELEASE);
            } catch (Exception e) {
                add("No pude iniciar: " + e);
            }
        }, getMainExecutor());
    }

    private Button button(LinearLayout row, String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }

    private void add(String line) {
        report.append(line).append('\n');
        log.setText(report);
    }

    private void setRunning(boolean running) {
        compare.setEnabled(!running);
        yuv.setEnabled(!running);
    }

    private void showPreviewOnly() {
        provider.unbindAll();
        Preview p = new Preview.Builder().build();
        p.setSurfaceProvider(preview.getSurfaceProvider());
        provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, p);
    }

    // ---------- Fase 2.1: comparación ----------

    private void variant(int mode, long series) {
        if (mode >= VendorModes.CODES.length) {
            add("=== FIN. Fotos en Pictures/CamaraIA/Laboratorio ===");
            showPreviewOnly();
            setRunning(false);
            return;
        }
        add("\n" + VendorModes.CODES[mode] + ") " + VendorModes.NAMES[mode]);
        if (!VendorModes.supported(mode, back)) {
            add("No declarado por el equipo, se omite.");
            variant(mode + 1, series);
            return;
        }
        try {
            provider.unbindAll();
            lastStill = lastAny = null;
            Preview.Builder pb = new Preview.Builder();
            VendorModes.apply(pb, mode);
            ImageCapture.Builder cb = new ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setFlashMode(ImageCapture.FLASH_MODE_OFF)
                    .setResolutionSelector(maximum());
            VendorModes.apply(cb, mode);
            new Camera2Interop.Extender<>(cb).setSessionCaptureCallback(
                    new CameraCaptureSession.CaptureCallback() {
                        @Override
                        public void onCaptureCompleted(CameraCaptureSession s, CaptureRequest r,
                                                       TotalCaptureResult result) {
                            Integer intent = result.get(CaptureResult.CONTROL_CAPTURE_INTENT);
                            if (intent != null && intent == CameraMetadata.CONTROL_CAPTURE_INTENT_STILL_CAPTURE)
                                lastStill = result;
                            lastAny = result;
                        }
                    });
            Preview p = pb.build();
            p.setSurfaceProvider(preview.getSurfaceProvider());
            ImageCapture capture = cb.build();
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, p, capture);
            // Espera a que exposición, blancos y enfoque se estabilicen
            handler.postDelayed(() -> shoot(capture, mode, series), 3000);
        } catch (Exception e) {
            add("Error: " + e);
            variant(mode + 1, series);
        }
    }

    private void shoot(ImageCapture capture, int mode, long series) {
        ContentValues v = MediaSaver.image("lab_" + series + "_" + VendorModes.CODES[mode]);
        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CamaraIA/Laboratorio");
        add(bench.start());
        long start = SystemClock.elapsedRealtime();
        capture.takePicture(new ImageCapture.OutputFileOptions.Builder(getContentResolver(),
                MediaSaver.IMAGES, v).build(), getMainExecutor(), new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults results) {
                add("Disparo a foto guardada: " + (SystemClock.elapsedRealtime() - start) + " ms");
                add(bench.stop());
                add(describe(results.getSavedUri()));
                add(applied());
                handler.postDelayed(() -> variant(mode + 1, series), 500);
            }

            @Override
            public void onError(ImageCaptureException e) {
                bench.stop();
                add("Falló la captura: " + e.getMessage());
                variant(mode + 1, series);
            }
        });
    }

    private String describe(Uri uri) {
        if (uri == null) return "Sin archivo";
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeStream(in, null, o);
            try (android.os.ParcelFileDescriptor f = getContentResolver().openFileDescriptor(uri, "r")) {
                return "Archivo: " + o.outWidth + "x" + o.outHeight + ", " + f.getStatSize() / 1024 + " KB";
            }
        } catch (Exception e) {
            return "No pude leer el archivo";
        }
    }

    /** Lo que la cámara informa haber aplicado, no lo que se pidió. */
    private String applied() {
        TotalCaptureResult r = lastStill != null ? lastStill : lastAny;
        if (r == null) return "La cámara no entregó datos de la toma";
        Long time = r.get(CaptureResult.SENSOR_EXPOSURE_TIME);
        return "Aplicado (" + (lastStill != null ? "foto" : "vista previa") + "): ruido "
                + r.get(CaptureResult.NOISE_REDUCTION_MODE) + ", nitidez " + r.get(CaptureResult.EDGE_MODE)
                + ", tonos " + r.get(CaptureResult.TONEMAP_MODE) + ", control "
                + r.get(CaptureResult.CONTROL_MODE) + ", escena " + r.get(CaptureResult.CONTROL_SCENE_MODE)
                + "\nISO " + r.get(CaptureResult.SENSOR_SENSITIVITY) + ", exposición "
                + (time == null ? "no informada" : String.format(Locale.US, "%.4f s", time / 1e9));
    }

    private ResolutionSelector maximum() {
        return new ResolutionSelector.Builder()
                .setAllowedResolutionMode(ResolutionSelector.PREFER_HIGHER_RESOLUTION_OVER_CAPTURE_RATE)
                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                .build();
    }

    // ---------- Fase 2.0: YUV a resolución máxima ----------

    private void measureYuv() {
        setRunning(true);
        add("\n=== YUV A RESOLUCIÓN MÁXIMA (sin fusionar) ===");
        try {
            provider.unbindAll();
            Preview p = new Preview.Builder().build();
            p.setSurfaceProvider(preview.getSurfaceProvider());
            ImageAnalysis ia = new ImageAnalysis.Builder()
                    .setResolutionSelector(maximum())
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build();
            add(bench.start());
            List<ByteBuffer> held = new ArrayList<>();
            long[] data = new long[4]; // inicio, cuadros, inicio de copia, terminado
            ia.setAnalyzer(analysis, image -> {
                try {
                    if (data[3] == 0) frame(image, data, held);
                } catch (Throwable t) {
                    finishYuv(data, held, "Se detuvo: " + t);
                } finally {
                    image.close();
                }
            });
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, p, ia);
            handler.postDelayed(() -> analysis.execute(() ->
                    finishYuv(data, held, "Tiempo agotado")), 15000);
        } catch (Exception e) {
            bench.stop();
            add("La combinación vista previa + YUV falló: " + e);
            showPreviewOnly();
            setRunning(false);
        }
    }

    /** Durante 3 s cuenta cuadros; después retiene hasta 6, de uno en uno. */
    private void frame(ImageProxy image, long[] data, List<ByteBuffer> held) {
        long now = SystemClock.elapsedRealtime();
        if (data[0] == 0) {
            data[0] = now;
            Size size = new Size(image.getWidth(), image.getHeight());
            post("Tamaño obtenido: " + size);
        }
        if (now - data[0] < 3000) {
            data[1]++;
            return;
        }
        if (data[2] == 0) {
            data[2] = now;
            post(String.format(Locale.US, "Cuadros por segundo: %.1f", data[1] / 3.0));
        }
        int bytes = 0;
        for (ImageProxy.PlaneProxy plane : image.getPlanes()) bytes += plane.getBuffer().remaining();
        ActivityManager.MemoryInfo m = bench.memory();
        if (m.lowMemory || m.availMem - bytes < m.threshold + 40L * 1048576) {
            finishYuv(data, held, "Se detiene por poca memoria con " + held.size() + " tomas");
            return;
        }
        ByteBuffer copy = ByteBuffer.allocateDirect(bytes);
        for (ImageProxy.PlaneProxy plane : image.getPlanes()) copy.put(plane.getBuffer());
        held.add(copy);
        post("Retenidas " + held.size() + " tomas: " + (long) held.size() * bytes / 1048576
                + " MB, a los " + (SystemClock.elapsedRealtime() - data[2]) + " ms, libre "
                + bench.memory().availMem / 1048576 + " MB");
        if (held.size() >= 6) finishYuv(data, held, "Completado: 6 tomas");
    }

    private void finishYuv(long[] data, List<ByteBuffer> held, String reason) {
        synchronized (data) {
            if (data[3] != 0) return;
            data[3] = 1;
        }
        String summary = bench.stop();
        held.clear();
        handler.post(() -> {
            add(reason);
            add(summary);
            handler.removeCallbacksAndMessages(null);
            if (!isDestroyed()) {
                showPreviewOnly();
                setRunning(false);
            }
        });
    }

    private void post(String line) {
        handler.post(() -> add(line));
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Salir a mitad de una prueba la cancela
        handler.removeCallbacksAndMessages(null);
        if (!compare.isEnabled()) finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        analysis.shutdown();
    }
}
