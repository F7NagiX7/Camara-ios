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
import android.view.GestureDetector;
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
import androidx.camera.video.FallbackStrategy;
import androidx.camera.video.MediaStoreOutputOptions;
import androidx.camera.video.PendingRecording;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;
import androidx.camera.video.Recorder;
import androidx.camera.video.Recording;
import androidx.camera.video.VideoCapture;
import androidx.camera.video.VideoRecordEvent;
import androidx.camera.view.PreviewView;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.Segmentation;
import com.google.mlkit.vision.segmentation.Segmenter;
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions;

import java.io.OutputStream;
import java.util.Locale;

public class MainActivity extends ComponentActivity {
    private static final int PERMISSION = 2, AUDIO = 3;
    private static final int VIDEO = 0, PHOTO = 1, PORTRAIT = 2;
    private static final int YELLOW = Color.rgb(255, 214, 10);

    private PreviewView preview;
    private ImageView thumb;
    private TextView flash, status, zoom1, zoom2;
    private final TextView[] modes = new TextView[3];
    private GradientDrawable core;
    private View shutter, flip;
    private ImageCapture capture;
    private Camera camera;
    private VideoCapture<Recorder> video;
    private Recording recording;
    private Uri last;
    private String lastType = "image/*";
    private int mode = PHOTO;
    private boolean lowEnd, busy, front;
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
        LinearLayout zooms = new LinearLayout(this);
        zoom1 = zoomButton(zooms, "1×");
        zoom2 = zoomButton(zooms, "2×");
        FrameLayout.LayoutParams zp = new FrameLayout.LayoutParams(-2, -2,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        zp.bottomMargin = dp(10);
        stage.addView(zooms, zp);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));

        // Modos
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        String[] names = {"VIDEO", "FOTO", "RETRATO"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            modes[i] = text(names[i], 13, i == mode ? YELLOW : Color.WHITE);
            modes[i].setOnClickListener(v -> setMode(m));
            row.addView(modes[i], new LinearLayout.LayoutParams(dp(92), -1));
        }
        root.addView(row, new LinearLayout.LayoutParams(-1, dp(44)));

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
        LayerDrawable shape = new LayerDrawable(new android.graphics.drawable.Drawable[]{ring, core = circle(Color.WHITE)});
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
            torch(recording != null);
        });
        shutter.setOnClickListener(v -> {
            if (mode == VIDEO) toggleVideo();
            else takePhoto();
        });
        flip.setOnClickListener(v -> {
            if (busy || recording != null) return;
            front = !front;
            startCamera();
        });
        zoom1.setOnClickListener(v -> zoom(1f));
        zoom2.setOnClickListener(v -> zoom(2f));
        thumb.setOnClickListener(v -> openLast());
        // Deslizar sobre el visor cambia de modo
        GestureDetector swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (Math.abs(vx) < Math.abs(vy) || Math.abs(vx) < dp(300)) return false;
                setMode(Math.max(VIDEO, Math.min(PORTRAIT, mode + (vx < 0 ? 1 : -1))));
                return true;
            }
        });
        preview.setOnTouchListener((v, e) -> {
            swipe.onTouchEvent(e);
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

    private void setMode(int value) {
        if (busy || recording != null || value == mode) return;
        mode = value;
        for (int i = 0; i < 3; i++) modes[i].setTextColor(i == mode ? YELLOW : Color.WHITE);
        core.setColor(mode == VIDEO ? Color.RED : Color.WHITE);
        status.setText(mode == PORTRAIT ? "Retrato: enfoca a una persona" : "");
        if (mode == VIDEO && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO);
        startCamera();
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
                CameraSelector lens = front ? CameraSelector.DEFAULT_FRONT_CAMERA
                        : CameraSelector.DEFAULT_BACK_CAMERA;
                provider.unbindAll();
                capture = null;
                video = null;
                // Solo se activa lo que el modo necesita, para celulares modestos
                if (mode == VIDEO) {
                    Recorder recorder = new Recorder.Builder().setQualitySelector(QualitySelector.from(
                            lowEnd ? Quality.SD : Quality.FHD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build();
                    video = VideoCapture.withOutput(recorder);
                    camera = provider.bindToLifecycle(this, lens, p, video);
                } else {
                    capture = new ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .setFlashMode(flashMode).build();
                    camera = provider.bindToLifecycle(this, lens, p, capture);
                }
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
                saved(uri, "image/*");
                if (mode == PORTRAIT && uri != null) blurBackground(uri);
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

    private void saved(Uri uri, String type) {
        if (uri == null) return;
        last = uri;
        lastType = type;
        try {
            thumb.setImageBitmap(getContentResolver().loadThumbnail(uri, new Size(200, 200), null));
        } catch (Exception ignored) {
            // El archivo ya está guardado; solo falta la miniatura.
        }
    }

    private void openLast() {
        if (last == null || recording != null) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(last, lastType)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (Exception e) {
            status.setText("No hay una app para abrirlo");
        }
    }

    private void torch(boolean recordingNow) {
        if (camera != null && camera.getCameraInfo().hasFlashUnit())
            camera.getCameraControl().enableTorch(
                    recordingNow && flashMode == ImageCapture.FLASH_MODE_ON);
    }

    private void toggleVideo() {
        if (recording != null) {
            recording.stop();
            return;
        }
        if (video == null || busy) return;
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, "video_" + System.currentTimeMillis() + ".mp4");
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CamaraIA");
        MediaStoreOutputOptions out = new MediaStoreOutputOptions.Builder(getContentResolver(),
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(values).build();
        PendingRecording pending = video.getOutput().prepareRecording(this, out);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            pending.withAudioEnabled();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        core.setCornerRadius(dp(8));
        core.setShape(GradientDrawable.RECTANGLE);
        torch(true);
        recording = pending.start(getMainExecutor(), event -> {
            if (event instanceof VideoRecordEvent.Status) {
                long sec = event.getRecordingStats().getRecordedDurationNanos() / 1_000_000_000L;
                status.setText(String.format(Locale.US, "● %02d:%02d", sec / 60, sec % 60));
            } else if (event instanceof VideoRecordEvent.Finalize) {
                VideoRecordEvent.Finalize end = (VideoRecordEvent.Finalize) event;
                recording = null;
                core.setShape(GradientDrawable.OVAL);
                torch(false);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                Uri uri = end.getOutputResults().getOutputUri();
                if (Uri.EMPTY.equals(uri)) status.setText("No se guardó el video");
                else {
                    status.setText("Video guardado");
                    saved(uri, "video/*");
                }
            }
        });
    }

    private void blurBackground(Uri uri) {
        setBusy(true);
        status.setText("Aplicando retrato...");
        final int max = lowEnd ? 1280 : 2048;
        final Bitmap input;
        try {
            input = ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, src) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        float s = Math.min(1f, max / (float) Math.max(w, h));
                        decoder.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
                    });
        } catch (Exception e) {
            finishPortrait("No pude aplicar el retrato");
            return;
        }
        Segmenter segmenter = Segmentation.getClient(new SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build());
        segmenter.process(InputImage.fromBitmap(input, 0))
                .addOnSuccessListener(mask -> new Thread(() -> {
                    try {
                        Bitmap out = Portrait.apply(input, mask);
                        Uri result = getContentResolver().insert(
                                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageValues("retrato"));
                        try (OutputStream o = getContentResolver().openOutputStream(result)) {
                            out.compress(Bitmap.CompressFormat.JPEG, 95, o);
                        }
                        runOnUiThread(() -> {
                            saved(result, "image/*");
                            finishPortrait("Retrato guardado");
                        });
                    } catch (Throwable t) {
                        runOnUiThread(() -> finishPortrait("No pude aplicar el retrato"));
                    } finally {
                        segmenter.close();
                    }
                }).start())
                .addOnFailureListener(e -> {
                    segmenter.close();
                    finishPortrait("No pude aplicar el retrato");
                });
    }

    private void finishPortrait(String message) {
        setBusy(false);
        status.setText(message);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != PERMISSION) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) startCamera();
        else status.setText("Sin permiso de cámara");
    }
}
