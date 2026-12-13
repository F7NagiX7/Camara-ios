package com.caleb.camaraia;

import android.Manifest;
import android.content.pm.PackageManager;
import android.app.ActivityManager;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.OutputStream;

public class MainActivity extends ComponentActivity {
    private static final int PICK = 1, CAMERA = 2;
    private ImageView view;
    private TextView status;
    private Button pick, shoot, enhance, compare, save;
    private Bitmap original, improved;
    private PreviewView preview;
    private ImageCapture capture;
    private boolean lowEnd, busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);
        lowEnd = mem.totalMem < 3L * 1024 * 1024 * 1024;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        status.setText(lowEnd ? "Modo ligero. Toma una foto." : "Toma una foto.");
        root.addView(status);

        preview = new PreviewView(this);
        preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        root.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));
        view = new ImageView(this);
        view.setVisibility(View.GONE);
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout row1 = new LinearLayout(this);
        pick = button(row1, "Galería");
        shoot = button(row1, "Tomar foto");
        enhance = button(row1, "Mejorar");
        root.addView(row1);
        LinearLayout row2 = new LinearLayout(this);
        compare = button(row2, "Mantén: original");
        save = button(row2, "Guardar");
        root.addView(row2);
        setContentView(root);

        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(i, PICK);
        });
        shoot.setOnClickListener(v -> {
            if (preview.getVisibility() == View.VISIBLE) takePhoto();
            else {
                showPhoto(false);
                status.setText("Toma una foto.");
                refresh();
            }
        });
        enhance.setOnClickListener(v -> runAi());
        save.setOnClickListener(v -> saveResult());
        compare.setOnTouchListener((v, e) -> {
            if (improved == null) return false;
            if (e.getAction() == MotionEvent.ACTION_DOWN) view.setImageBitmap(original);
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                view.setImageBitmap(improved);
            return true;
        });
        refresh();
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
    }

    private Button button(LinearLayout row, String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        row.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }

    private void refresh() {
        pick.setEnabled(!busy);
        shoot.setEnabled(!busy);
        shoot.setText(preview.getVisibility() == View.VISIBLE ? "Tomar foto" : "Otra foto");
        enhance.setEnabled(!busy && original != null);
        compare.setEnabled(!busy && improved != null);
        save.setEnabled(!busy && improved != null);
    }

    private ContentValues imageValues(String name) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, name + "_" + System.currentTimeMillis() + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CamaraIA");
        return v;
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview p = new Preview.Builder().build();
                p.setSurfaceProvider(preview.getSurfaceProvider());
                capture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, p, capture);
            } catch (Exception e) {
                status.setText("No pude abrir la cámara.");
            }
        }, getMainExecutor());
    }

    private void takePhoto() {
        if (capture == null) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, CAMERA);
            return;
        }
        busy = true;
        refresh();
        status.setText("Tomando foto, no te muevas...");
        ContentValues values = imageValues("foto");
        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(), MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values).build();
        capture.takePicture(options, getMainExecutor(), new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults results) {
                busy = false;
                showPhoto(true);
                load(results.getSavedUri());
                if (original != null) runAi();
            }

            @Override
            public void onError(ImageCaptureException e) {
                busy = false;
                status.setText("No pude tomar la foto.");
                refresh();
            }
        });
    }

    private void showPhoto(boolean photo) {
        view.setVisibility(photo ? View.VISIBLE : View.GONE);
        preview.setVisibility(photo ? View.GONE : View.VISIBLE);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(req, permissions, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startCamera();
        else status.setText("Sin permiso de cámara. Puedes usar la galería.");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (data != null && data.getData() != null) {
            showPhoto(true);
            load(data.getData());
        }
    }

    private void load(Uri uri) {
        // Límite de entrada: la IA trabaja sobre esto y entrega el doble.
        final int max = lowEnd ? 384 : 768;
        try {
            original = ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, src) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        float s = Math.min(1f, max / (float) Math.max(w, h));
                        decoder.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
                    });
            improved = null;
            view.setImageBitmap(original);
            status.setText("Lista para mejorar (" + original.getWidth() + "x" + original.getHeight() + ")");
        } catch (Exception e) {
            status.setText("No pude abrir la imagen.");
        }
        refresh();
    }

    private void runAi() {
        busy = true;
        refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText("Cargando IA...");
        final Bitmap input = original;
        new Thread(() -> {
            try {
                Bitmap out = Upscaler.run(getApplicationContext(), input, (done, total) ->
                        runOnUiThread(() -> status.setText("Mejorando " + done + "/" + total
                                + " (no cierres la app)")));
                runOnUiThread(() -> {
                    improved = out;
                    view.setImageBitmap(out);
                    finishAi("");
                    saveResult();
                });
            } catch (Throwable t) {
                runOnUiThread(() -> finishAi("Error: " + t.getMessage()));
            }
        }).start();
    }

    private void finishAi(String msg) {
        busy = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText(msg);
        refresh();
    }

    private void saveResult() {
        try {
            Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageValues("mejorada"));
            try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                improved.compress(Bitmap.CompressFormat.JPEG, 95, o);
            }
            status.setText("Guardada en Pictures/CamaraIA");
        } catch (Exception e) {
            status.setText("No pude guardar.");
        }
    }
}
