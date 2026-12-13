package com.caleb.camaraia;

import android.Manifest;
import android.app.ActivityManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.OutputStream;

public class MainActivity extends ComponentActivity {
    private static final int PICK = 1, PERMISSION = 2;
    private static final int YELLOW = Color.rgb(255, 214, 10);

    private PreviewView preview;
    private ImageView photo, thumb;
    private TextView flash, status, zoom1, zoom2, modePhoto, modeAi;
    private View shutter, flip;
    private ImageCapture capture;
    private Camera camera;
    private Bitmap original, improved;
    private boolean lowEnd, busy, front, aiMode;
    private int flashMode = ImageCapture.FLASH_MODE_OFF;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);
        lowEnd = mem.totalMem < 3L * 1024 * 1024 * 1024;
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        // Barra superior
        FrameLayout top = new FrameLayout(this);
        flash = text("⚡ No", 14, Color.WHITE);
        top.addView(flash, new FrameLayout.LayoutParams(dp(72), -1, Gravity.START));
        status = text("", 13, YELLOW);
        top.addView(status, new FrameLayout.LayoutParams(-1, -1));
        ((FrameLayout.LayoutParams) status.getLayoutParams()).setMargins(dp(72), 0, dp(72), 0);
        root.addView(top, new LinearLayout.LayoutParams(-1, dp(48)));

        // Visor
        FrameLayout stage = new FrameLayout(this);
        preview = new PreviewView(this);
        preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        stage.addView(preview);
        photo = new ImageView(this);
        photo.setBackgroundColor(Color.BLACK);
        photo.setVisibility(View.GONE);
        stage.addView(photo);
        LinearLayout zooms = new LinearLayout(this);
        zoom1 = zoomButton(zooms, "1×");
        zoom2 = zoomButton(zooms, "2×");
        FrameLayout.LayoutParams zp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        zp.bottomMargin = dp(10);
        stage.addView(zooms, zp);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        // Modos
        LinearLayout modes = new LinearLayout(this);
        modes.setGravity(Gravity.CENTER);
        modePhoto = text("FOTO", 13, YELLOW);
        modeAi = text("IA", 13, Color.WHITE);
        modes.addView(modePhoto, new LinearLayout.LayoutParams(dp(72), -1));
        modes.addView(modeAi, new LinearLayout.LayoutParams(dp(72), -1));
        root.addView(modes, new LinearLayout.LayoutParams(-1, dp(44)));

        // Miniatura, disparador y cambio de cámara
        FrameLayout bottom = new FrameLayout(this);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(rounded(Color.rgb(44, 44, 46), 8));
        thumb.setClipToOutline(true);
        bottom.addView(thumb, placed(52, Gravity.START));
        shutter = new View(this);
        GradientDrawable ring = circle(Color.TRANSPARENT);
        ring.setStroke(dp(4), Color.WHITE);
        LayerDrawable shape = new LayerDrawable(new android.graphics.drawable.Drawable[]{ring, circle(Color.WHITE)});
        shape.setLayerInset(1, dp(7), dp(7), dp(7), dp(7));
        shutter.setBackground(shape);
        bottom.addView(shutter, placed(76, Gravity.CENTER_HORIZONTAL));
        TextView flipText = text("⟲", 26, Color.WHITE);
        flipText.setBackground(circle(Color.rgb(44, 44, 46)));
        flip = flipText;
        bottom.addView(flip, placed(52, Gravity.END));
        bottom.setPadding(dp(24), 0, dp(24), 0);
        root.addView(bottom, new LinearLayout.LayoutParams(-1, dp(112)));
        setContentView(root);

        flash.setOnClickListener(v -> {
            flashMode = flashMode == ImageCapture.FLASH_MODE_OFF ? ImageCapture.FLASH_MODE_ON
                    : flashMode == ImageCapture.FLASH_MODE_ON ? ImageCapture.FLASH_MODE_AUTO
                    : ImageCapture.FLASH_MODE_OFF;
            flash.setText(flashMode == ImageCapture.FLASH_MODE_ON ? "⚡ Sí"
                    : flashMode == ImageCapture.FLASH_MODE_AUTO ? "⚡ Auto" : "⚡ No");
            if (capture != null) capture.setFlashMode(flashMode);
        });
        modePhoto.setOnClickListener(v -> setMode(false));
        modeAi.setOnClickListener(v -> setMode(true));
        shutter.setOnClickListener(v -> {
            if (photo.getVisibility() == View.VISIBLE) closePhoto();
            else takePhoto();
        });
        flip.setOnClickListener(v -> {
            if (busy) return;
            front = !front;
            startCamera();
        });
        zoom1.setOnClickListener(v -> zoom(1f));
        zoom2.setOnClickListener(v -> zoom(2f));
        thumb.setOnClickListener(v -> {
            if (busy) return;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            startActivityForResult(i, PICK);
        });
        // Mantener presionada la foto mejorada muestra la original
        photo.setOnTouchListener((v, e) -> {
            if (improved != null) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) photo.setImageBitmap(original);
                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL)
                    photo.setImageBitmap(improved);
            }
            return true;
        });

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera();
        else requestPermissions(new String[]{Manifest.permission.CAMERA}, PERMISSION);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private FrameLayout.LayoutParams placed(int size, int side) {
        return new FrameLayout.LayoutParams(dp(size), dp(size), side | Gravity.CENTER_VERTICAL);
    }

    private TextView zoomButton(LinearLayout row, String value) {
        TextView t = text(value, 13, value.startsWith("1") ? YELLOW : Color.WHITE);
        t.setBackground(circle(0x99000000));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(40), dp(40));
        p.setMargins(dp(4), 0, dp(4), 0);
        row.addView(t, p);
        return t;
    }

    private void setMode(boolean ai) {
        if (busy) return;
        aiMode = ai;
        modePhoto.setTextColor(ai ? Color.WHITE : YELLOW);
        modeAi.setTextColor(ai ? YELLOW : Color.WHITE);
        status.setText(ai ? "IA: lenta, menor tamaño" : "");
    }

    private void zoom(float ratio) {
        if (camera == null) return;
        camera.getCameraControl().setZoomRatio(ratio);
        zoom1.setTextColor(ratio == 1f ? YELLOW : Color.WHITE);
        zoom2.setTextColor(ratio == 2f ? YELLOW : Color.WHITE);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview p = new Preview.Builder().build();
                p.setSurfaceProvider(preview.getSurfaceProvider());
                capture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .setFlashMode(flashMode).build();
                provider.unbindAll();
                camera = provider.bindToLifecycle(this, front ? CameraSelector.DEFAULT_FRONT_CAMERA
                        : CameraSelector.DEFAULT_BACK_CAMERA, p, capture);
                zoom(1f);
            } catch (Exception e) {
                status.setText("No pude abrir la cámara");
            }
        }, getMainExecutor());
    }

    private ContentValues imageValues(String name) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, name + "_" + System.currentTimeMillis() + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CamaraIA");
        return v;
    }

    private void takePhoto() {
        if (busy) return;
        if (capture == null) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, PERMISSION);
            return;
        }
        setBusy(true);
        preview.animate().alpha(0.2f).setDuration(60)
                .withEndAction(() -> preview.animate().alpha(1f).setDuration(120));
        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(), MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                imageValues("foto")).build();
        capture.takePicture(options, getMainExecutor(), new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults results) {
                setBusy(false);
                Uri uri = results.getSavedUri();
                showThumb(uri);
                if (aiMode && load(uri)) runAi();
            }

            @Override
            public void onError(ImageCaptureException e) {
                setBusy(false);
                status.setText("No pude tomar la foto");
            }
        });
    }

    private void setBusy(boolean value) {
        busy = value;
        shutter.setAlpha(value ? 0.4f : 1f);
    }

    private void showThumb(Uri uri) {
        if (uri == null) return;
        try {
            thumb.setImageBitmap(getContentResolver().loadThumbnail(uri, new Size(200, 200), null));
        } catch (Exception ignored) {
            // La foto ya está guardada; solo falta la miniatura.
        }
    }

    private boolean load(Uri uri) {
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
            photo.setImageBitmap(original);
            photo.setVisibility(View.VISIBLE);
            return true;
        } catch (Exception e) {
            status.setText("No pude abrir la imagen");
            return false;
        }
    }

    private void closePhoto() {
        if (busy) return;
        photo.setVisibility(View.GONE);
        photo.setImageDrawable(null);
        original = improved = null;
        status.setText("");
    }

    private void runAi() {
        setBusy(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText("Cargando IA...");
        final Bitmap input = original;
        new Thread(() -> {
            try {
                Bitmap out = Upscaler.run(getApplicationContext(), input, (done, total) ->
                        runOnUiThread(() -> status.setText("Mejorando " + 100 * done / total + "%")));
                runOnUiThread(() -> {
                    improved = out;
                    photo.setImageBitmap(out);
                    finishAi(saveResult() ? "Guardada" : "No pude guardar");
                });
            } catch (Throwable t) {
                runOnUiThread(() -> finishAi("Error: " + t.getMessage()));
            }
        }).start();
    }

    private void finishAi(String message) {
        setBusy(false);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText(message);
    }

    private boolean saveResult() {
        try {
            Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageValues("mejorada"));
            try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                improved.compress(Bitmap.CompressFormat.JPEG, 95, o);
            }
            showThumb(uri);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        // Una foto elegida de la galería siempre se mejora con IA
        if (request == PICK && result == RESULT_OK && data != null && data.getData() != null
                && !busy && load(data.getData())) runAi();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startCamera();
        else status.setText("Sin permiso de cámara");
    }
}
