package com.caleb.camaraia;

import android.Manifest;
import android.app.ActivityManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Size;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.ScaleGestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.core.Camera;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExposureState;
import androidx.camera.core.FocusMeteringAction;
import androidx.camera.core.ZoomState;
import androidx.camera.core.resolutionselector.AspectRatioStrategy;
import androidx.camera.core.resolutionselector.ResolutionSelector;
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

    private static final int GLASS = 0x73303033;
    private static final String[] STYLES = {"Normal", "Vívido", "Cálido", "Frío", "B/N"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView[] modes = new TextView[3];
    private final TextView[] zoomPills = new TextView[3];
    private final float[] zoomValues = {0.5f, 1f, 2f};
    private PreviewView preview;
    private ImageView thumb;
    private TextView flash, status, countdown, menuButton, timerItem, ratioItem, gridItem, styleItem, flashItem;
    private LinearLayout menu;
    private SeekBar exposure;
    private View shutter, flip, grid, focusBox;
    private GradientDrawable core;
    private ImageCapture capture;
    private Camera camera;
    private VideoCapture<Recorder> video;
    private Recording recording;
    private Uri last;
    private String lastType = "image/*";
    private int mode = PHOTO, timer, style, seconds;
    private boolean lowEnd, busy, front, wide;
    private int flashMode = ImageCapture.FLASH_MODE_OFF;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);
        lowEnd = mem.totalMem < 3L * 1024 * 1024 * 1024;
        getWindow().setStatusBarColor(Color.BLACK);
        getWindow().setNavigationBarColor(Color.BLACK);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        preview = new PreviewView(this);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-1, -1);
        pp.topMargin = dp(56);
        pp.bottomMargin = dp(150);
        root.addView(preview, pp);
        grid = new View(this) {
            private final Paint paint = new Paint();

            @Override
            protected void onDraw(Canvas canvas) {
                paint.setColor(0x80ffffff);
                for (int i = 1; i < 3; i++) {
                    canvas.drawLine(getWidth() * i / 3f, 0, getWidth() * i / 3f, getHeight(), paint);
                    canvas.drawLine(0, getHeight() * i / 3f, getWidth(), getHeight() * i / 3f, paint);
                }
            }
        };
        grid.setVisibility(View.GONE);
        root.addView(grid, new FrameLayout.LayoutParams(pp));
        focusBox = new View(this);
        GradientDrawable square = new GradientDrawable();
        square.setStroke(dp(1), YELLOW);
        focusBox.setBackground(square);
        focusBox.setVisibility(View.GONE);
        root.addView(focusBox, new FrameLayout.LayoutParams(dp(72), dp(72)));
        countdown = text("", 90, Color.WHITE);
        root.addView(countdown, new FrameLayout.LayoutParams(-1, -1));

        // Arriba: flash, estado y menú
        flash = text("⚡", 18, Color.WHITE);
        flash.setBackground(glass(22));
        root.addView(flash, at(44, 44, Gravity.TOP | Gravity.START, 16, 8, 0, 0));
        status = text("", 13, YELLOW);
        root.addView(status, at(-1, 44, Gravity.TOP, 68, 8, 68, 0));
        menuButton = text("⠿", 20, Color.WHITE);
        menuButton.setBackground(glass(22));
        root.addView(menuButton, at(44, 44, Gravity.TOP | Gravity.END, 0, 8, 16, 0));

        // Zoom
        LinearLayout zooms = new LinearLayout(this);
        zooms.setPadding(dp(2), dp(2), dp(2), dp(2));
        String[] labels = {".5", "1×", "2"};
        for (int i = 0; i < 3; i++) {
            final float value = zoomValues[i];
            zoomPills[i] = text(labels[i], 13, Color.WHITE);
            zoomPills[i].setBackground(circle(GLASS));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(38), dp(38));
            p.setMargins(dp(3), 0, dp(3), 0);
            zooms.addView(zoomPills[i], p);
            zoomPills[i].setOnClickListener(v -> zoom(value));
        }
        root.addView(zooms, at(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 164));

        // Disparador
        shutter = new View(this);
        GradientDrawable ring = circle(GLASS);
        ring.setStroke(dp(3), 0xccffffff);
        LayerDrawable shape = new LayerDrawable(new android.graphics.drawable.Drawable[]{ring, core = circle(Color.WHITE)});
        shape.setLayerInset(1, dp(7), dp(7), dp(7), dp(7));
        shutter.setBackground(shape);
        root.addView(shutter, at(76, 76, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 76));

        // Abajo: miniatura redonda, selector de modos y cambio de cámara
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(circle(GLASS));
        thumb.setClipToOutline(true);
        root.addView(thumb, at(48, 48, Gravity.BOTTOM | Gravity.START, 16, 0, 0, 16));
        LinearLayout row = new LinearLayout(this);
        row.setBackground(glass(24));
        row.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] names = {"VIDEO", "FOTO", "RETRATO"};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            modes[i] = text(names[i], 11, i == mode ? YELLOW : Color.WHITE);
            modes[i].setOnClickListener(v -> setMode(m));
            row.addView(modes[i], new LinearLayout.LayoutParams(dp(68), -1));
        }
        highlightMode();
        root.addView(row, at(-2, 48, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 16));
        TextView flipText = text("⟲", 24, Color.WHITE);
        flipText.setBackground(circle(GLASS));
        flip = flipText;
        root.addView(flip, at(48, 48, Gravity.BOTTOM | Gravity.END, 0, 0, 16, 16));

        buildMenu(root);
        setContentView(root);

        flash.setOnClickListener(v -> nextFlash());
        menuButton.setOnClickListener(v -> menu.setVisibility(
                menu.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        shutter.setOnClickListener(v -> press());
        flip.setOnClickListener(v -> {
            if (busy || recording != null) return;
            stopTimer();
            front = !front;
            startCamera();
        });
        thumb.setOnClickListener(v -> openLast());
        setupGestures();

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

    private void buildMenu(FrameLayout root) {
        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackground(rounded(0xe6252528, 28));
        menu.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout first = new LinearLayout(this), second = new LinearLayout(this);
        flashItem = item(first, "Flash\nNo");
        timerItem = item(first, "Timer\nNo");
        ratioItem = item(first, "Formato\n4:3");
        gridItem = item(second, "Cuadrícula\nNo");
        styleItem = item(second, "Estilo\nNormal");
        menu.addView(first);
        menu.addView(second);
        TextView label = text("Exposición", 12, Color.WHITE);
        menu.addView(label);
        exposure = new SeekBar(this);
        menu.addView(exposure);
        menu.setVisibility(View.GONE);
        root.addView(menu, at(-1, -2, Gravity.TOP, 16, 60, 16, 0));

        flashItem.setOnClickListener(v -> nextFlash());
        timerItem.setOnClickListener(v -> {
            timer = timer == 0 ? 3 : timer == 3 ? 10 : 0;
            timerItem.setText("Timer\n" + (timer == 0 ? "No" : timer + " s"));
        });
        ratioItem.setOnClickListener(v -> {
            if (busy || recording != null) return;
            wide = !wide;
            ratioItem.setText("Formato\n" + (wide ? "16:9" : "4:3"));
            startCamera();
        });
        gridItem.setOnClickListener(v -> {
            boolean on = grid.getVisibility() != View.VISIBLE;
            grid.setVisibility(on ? View.VISIBLE : View.GONE);
            gridItem.setText("Cuadrícula\n" + (on ? "Sí" : "No"));
        });
        styleItem.setOnClickListener(v -> {
            if (mode == VIDEO) {
                status.setText("Los estilos son solo para fotos");
                return;
            }
            style = (style + 1) % STYLES.length;
            applyStylePreview();
        });
        exposure.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser && camera != null) camera.getCameraControl().setExposureCompensationIndex(
                        progress + camera.getCameraInfo().getExposureState()
                                .getExposureCompensationRange().getLower());
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) { }

            @Override
            public void onStopTrackingTouch(SeekBar bar) { }
        });
    }

    private TextView item(LinearLayout row, String value) {
        TextView t = text(value, 12, Color.WHITE);
        t.setBackground(rounded(0x40ffffff, 20));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(64), 1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(t, p);
        return t;
    }

    private GradientDrawable glass(int radius) {
        GradientDrawable d = rounded(GLASS, radius);
        d.setStroke(1, 0x55ffffff);
        return d;
    }

    private FrameLayout.LayoutParams at(int w, int h, int gravity, int l, int t, int r, int b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                w < 0 ? w : dp(w), h < 0 ? h : dp(h), gravity);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private void nextFlash() {
        flashMode = flashMode == ImageCapture.FLASH_MODE_OFF ? ImageCapture.FLASH_MODE_ON
                : flashMode == ImageCapture.FLASH_MODE_ON ? ImageCapture.FLASH_MODE_AUTO
                : ImageCapture.FLASH_MODE_OFF;
        String name = flashMode == ImageCapture.FLASH_MODE_ON ? "Sí"
                : flashMode == ImageCapture.FLASH_MODE_AUTO ? "Auto" : "No";
        flashItem.setText("Flash\n" + name);
        flash.setTextColor(flashMode == ImageCapture.FLASH_MODE_OFF ? Color.WHITE : YELLOW);
        if (capture != null) capture.setFlashMode(flashMode);
        torch(recording != null);
    }

    private ColorMatrix styleMatrix() {
        ColorMatrix m = new ColorMatrix();
        if (style == 1) m.setSaturation(1.35f);
        if (style == 2) m.setScale(1.08f, 1.0f, 0.9f, 1);
        if (style == 3) m.setScale(0.92f, 1.0f, 1.08f, 1);
        if (style == 4) m.setSaturation(0);
        return m;
    }

    private void applyStylePreview() {
        int shown = mode == VIDEO ? 0 : style;
        styleItem.setText("Estilo\n" + STYLES[shown]);
        Paint paint = new Paint();
        if (shown != 0) paint.setColorFilter(new ColorMatrixColorFilter(styleMatrix()));
        preview.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    private void highlightMode() {
        for (int i = 0; i < 3; i++) {
            modes[i].setTextColor(i == mode ? YELLOW : Color.WHITE);
            modes[i].setBackground(i == mode ? rounded(0x50ffffff, 20) : null);
        }
    }

    private void setMode(int value) {
        if (busy || recording != null || value == mode) return;
        stopTimer();
        mode = value;
        highlightMode();
        applyStylePreview();
        menu.setVisibility(View.GONE);
        core.setColor(mode == VIDEO ? Color.RED : Color.WHITE);
        status.setText(mode == PORTRAIT ? "Enfoca a una persona" : "");
        if (mode == VIDEO && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO);
        startCamera();
    }

    private void setupGestures() {
        ScaleGestureDetector pinch = new ScaleGestureDetector(this,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override
                    public boolean onScale(ScaleGestureDetector d) {
                        if (camera == null) return true;
                        ZoomState z = camera.getCameraInfo().getZoomState().getValue();
                        if (z != null) zoom(z.getZoomRatio() * d.getScaleFactor());
                        return true;
                    }
                });
        GestureDetector touch = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (menu.getVisibility() == View.VISIBLE) menu.setVisibility(View.GONE);
                else focus(e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (pinch.isInProgress() || Math.abs(vx) < Math.abs(vy) || Math.abs(vx) < dp(300)) return false;
                setMode(Math.max(VIDEO, Math.min(PORTRAIT, mode + (vx < 0 ? 1 : -1))));
                return true;
            }
        });
        preview.setOnTouchListener((v, e) -> {
            pinch.onTouchEvent(e);
            touch.onTouchEvent(e);
            return true;
        });
    }

    private void focus(float x, float y) {
        if (camera == null) return;
        camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(
                preview.getMeteringPointFactory().createPoint(x, y)).build());
        focusBox.setX(preview.getX() + x - dp(36));
        focusBox.setY(preview.getY() + y - dp(36));
        focusBox.setVisibility(View.VISIBLE);
        focusBox.setScaleX(1.4f);
        focusBox.setScaleY(1.4f);
        focusBox.animate().scaleX(1).scaleY(1).setDuration(200)
                .withEndAction(() -> focusBox.postDelayed(() -> focusBox.setVisibility(View.GONE), 700));
    }

    private void press() {
        shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        menu.setVisibility(View.GONE);
        if (seconds > 0) stopTimer();
        else if (recording != null) toggleVideo();
        else if (timer > 0 && !busy) {
            seconds = timer;
            tick();
        } else shoot();
    }

    private void shoot() {
        if (mode == VIDEO) toggleVideo();
        else takePhoto();
    }

    private void tick() {
        if (seconds == 0) {
            countdown.setText("");
            shoot();
            return;
        }
        countdown.setText(String.valueOf(seconds));
        handler.postDelayed(() -> {
            seconds--;
            tick();
        }, 1000);
    }

    private void stopTimer() {
        handler.removeCallbacksAndMessages(null);
        seconds = 0;
        countdown.setText("");
    }

    @Override
    protected void onPause() {
        stopTimer();
        super.onPause();
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getRepeatCount() == 0) press();
            return true;
        }
        return super.onKeyDown(key, event);
    }

    private void zoom(float ratio) {
        if (camera == null) return;
        ZoomState z = camera.getCameraInfo().getZoomState().getValue();
        if (z == null) return;
        float r = Math.max(z.getMinZoomRatio(), Math.min(z.getMaxZoomRatio(), ratio));
        camera.getCameraControl().setZoomRatio(r);
        int active = r < 1 ? 0 : r < 2 ? 1 : 2;
        for (int i = 0; i < 3; i++) zoomPills[i].setTextColor(i == active ? YELLOW : Color.WHITE);
        zoomPills[0].setVisibility(z.getMinZoomRatio() < 1 ? View.VISIBLE : View.GONE);
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                ResolutionSelector ratio = new ResolutionSelector.Builder().setAspectRatioStrategy(wide
                        ? AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
                        : AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build();
                Preview p = new Preview.Builder().setResolutionSelector(ratio).build();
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
                            .setResolutionSelector(ratio)
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .setFlashMode(flashMode).build();
                    camera = provider.bindToLifecycle(this, lens, p, capture);
                }
                zoom(1f);
                ExposureState state = camera.getCameraInfo().getExposureState();
                exposure.setEnabled(state.isExposureCompensationSupported());
                exposure.setMax(state.getExposureCompensationRange().getUpper()
                        - state.getExposureCompensationRange().getLower());
                exposure.setProgress(state.getExposureCompensationIndex()
                        - state.getExposureCompensationRange().getLower());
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
                if (uri == null) return;
                if (mode == PORTRAIT) blurBackground(uri);
                else if (style != 0) applyStyle(uri);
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

    private Bitmap decode(Uri uri, int max) throws java.io.IOException {
        return ImageDecoder.decodeBitmap(
                ImageDecoder.createSource(getContentResolver(), uri), (decoder, info, src) -> {
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                    float s = Math.min(1f, max / (float) Math.max(w, h));
                    decoder.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
                });
    }

    private Bitmap styled(Bitmap in) {
        if (style == 0) return in;
        Bitmap out = Bitmap.createBitmap(in.getWidth(), in.getHeight(), Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(styleMatrix()));
        new Canvas(out).drawBitmap(in, 0, 0, paint);
        return out;
    }

    private void applyStyle(Uri uri) {
        setBusy(true);
        new Thread(() -> {
            String message = "";
            try {
                Bitmap out = styled(decode(uri, lowEnd ? 2560 : 4096));
                try (OutputStream o = getContentResolver().openOutputStream(uri, "wt")) {
                    out.compress(Bitmap.CompressFormat.JPEG, 95, o);
                }
            } catch (Throwable t) {
                message = "No pude aplicar el estilo";
            }
            String result = message;
            runOnUiThread(() -> {
                saved(uri, "image/*");
                finishPortrait(result);
            });
        }).start();
    }

    private void blurBackground(Uri uri) {
        setBusy(true);
        status.setText("Aplicando retrato...");
        final int max = lowEnd ? 1280 : 2048;
        final Bitmap input;
        try {
            input = styled(decode(uri, max));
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
