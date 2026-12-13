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
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.ScaleGestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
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

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

public class MainActivity extends ComponentActivity {
    private static final int PERMISSION = 2, AUDIO = 3;
    private static final int TIMELAPSE = 0, SLOW = 1, VIDEO = 2, PHOTO = 3, PORTRAIT = 4, PANO = 5;
    private static final String[] NAMES = {"TIME-LAPSE", "CÁMARA LENTA", "VIDEO", "FOTO", "RETRATO", "PANO"};
    private static final int YELLOW = Color.rgb(255, 214, 10);

    private static final int GLASS = 0x66000000;
    private static final int DARK = 0xff1c1c1e;
    private static final String[] STYLES = {"ORIGINAL", "VÍVIDO", "VÍVIDO CÁLIDO", "VÍVIDO FRÍO",
            "DRAMÁTICO", "DRAMÁTICO CÁLIDO", "DRAMÁTICO FRÍO", "MONO", "PLATA", "NOIR"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView[] modes = new TextView[NAMES.length];
    private final TextView[] zoomPills = new TextView[4];
    private final float[] zoomValues = {0.5f, 1f, 2f, 3f};
    private PreviewView preview;
    private ImageView thumb;
    private TextView status, countdown, timerLabel, ratioLabel, styleName, clock, quality;
    private Icon live, pause, flashIcon, liveIcon, timerIcon;
    private View snap;
    private boolean liveOn, paused;
    private Recording liveClip;
    private Icon flash, chevron;
    private ZoomWheel wheel;
    private HorizontalScrollView modeScroll, filterScroll;
    private LinearLayout filterRow, zoomRow;
    private Panorama panorama;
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
        pp.bottomMargin = dp(160);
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

        // Barra superior
        flash = new Icon(this, Icon.FLASH);
        root.addView(flash, at(48, 48, Gravity.TOP | Gravity.START, 10, 4, 0, 0));
        chevron = new Icon(this, Icon.CHEVRON);
        chevron.setBackground(circle(DARK));
        root.addView(chevron, at(30, 30, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 13, 0, 0));
        live = new Icon(this, Icon.LIVE);
        root.addView(live, at(48, 48, Gravity.TOP | Gravity.END, 0, 4, 10, 0));
        clock = text("00:00:00", 20, Color.WHITE);
        clock.setTypeface(Typeface.MONOSPACE);
        clock.setVisibility(View.GONE);
        root.addView(clock, at(130, 30, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 13, 0, 0));
        quality = text("", 13, Color.WHITE);
        quality.setVisibility(View.GONE);
        root.addView(quality, at(90, 48, Gravity.TOP | Gravity.END, 0, 4, 8, 0));
        status = text("", 13, YELLOW);
        root.addView(status, at(-1, 24, Gravity.TOP, 16, 60, 16, 0));

        // Zoom: tocar los círculos o deslizar sobre ellos abre la rueda
        zoomRow = new LinearLayout(this);
        zoomRow.setBackground(rounded(0x40000000, 22));
        zoomRow.setPadding(dp(2), dp(2), dp(2), dp(2));
        for (int i = 0; i < 4; i++) {
            final float value = zoomValues[i];
            zoomPills[i] = text(i == 1 ? "1×" : ZoomWheel.label(value), 13, Color.WHITE);
            zoomPills[i].setBackground(circle(GLASS));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(38), dp(38));
            p.setMargins(dp(3), 0, dp(3), 0);
            zoomRow.addView(zoomPills[i], p);
            dragZoom(zoomPills[i], value);
        }
        root.addView(zoomRow, at(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 170));
        wheel = new ZoomWheel(this);
        wheel.setVisibility(View.GONE);
        root.addView(wheel, at(-1, 110, Gravity.BOTTOM, 0, 0, 0, 158));

        // Carrusel de modos: el elegido queda siempre al centro
        modeScroll = new HorizontalScrollView(this);
        modeScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout modeRow = new LinearLayout(this);
        int half = getResources().getDisplayMetrics().widthPixels / 2;
        modeRow.setPadding(half, 0, half, 0);
        for (int i = 0; i < NAMES.length; i++) {
            final int m = i;
            modes[i] = text(NAMES[i], 13, Color.WHITE);
            modes[i].setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
            modes[i].setLetterSpacing(0.04f);
            modes[i].setSingleLine(true);
            modes[i].setPadding(dp(12), 0, dp(12), 0);
            modes[i].setOnClickListener(v -> setMode(m));
            modeRow.addView(modes[i], new LinearLayout.LayoutParams(-2, dp(36)));
        }
        modeScroll.addView(modeRow);
        root.addView(modeScroll, at(-1, 36, Gravity.BOTTOM, 0, 0, 0, 118));
        modeScroll.post(this::highlightMode);

        // Disparador: aro blanco y centro sólido
        shutter = new View(this);
        GradientDrawable ring = circle(Color.TRANSPARENT);
        ring.setStroke(dp(4), Color.WHITE);
        LayerDrawable shape = new LayerDrawable(new android.graphics.drawable.Drawable[]{ring, core = circle(Color.WHITE)});
        shape.setLayerInset(1, dp(7), dp(7), dp(7), dp(7));
        shutter.setBackground(shape);
        root.addView(shutter, at(76, 76, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 30));

        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackground(rounded(DARK, 6));
        thumb.setClipToOutline(true);
        root.addView(thumb, at(50, 50, Gravity.BOTTOM | Gravity.START, 24, 0, 0, 43));
        Icon flipIcon = new Icon(this, Icon.FLIP);
        flipIcon.setBackground(circle(DARK));
        flip = flipIcon;
        root.addView(flip, at(50, 50, Gravity.BOTTOM | Gravity.END, 0, 0, 24, 43));

        pause = new Icon(this, Icon.PAUSE);
        pause.setBackground(circle(GLASS));
        pause.setVisibility(View.GONE);
        root.addView(pause, at(56, 56, Gravity.BOTTOM | Gravity.START, 32, 0, 0, 40));
        snap = new View(this);
        GradientDrawable snapRing = circle(Color.WHITE);
        snapRing.setStroke(dp(5), 0xff5a5a5e);
        snap.setBackground(snapRing);
        snap.setVisibility(View.GONE);
        root.addView(snap, at(56, 56, Gravity.BOTTOM | Gravity.END, 0, 0, 32, 40));
        pause.setOnClickListener(v -> {
            if (recording == null) return;
            paused = !paused;
            if (paused) recording.pause();
            else recording.resume();
            pause.setAlpha(1f);
            clock.setAlpha(paused ? 0.5f : 1f);
        });
        snap.setOnClickListener(v -> snapshot());

        // Filtros en miniaturas sobre el disparador
        styleName = text("", 13, Color.BLACK);
        styleName.setBackground(rounded(Color.WHITE, 4));
        styleName.setPadding(dp(8), dp(3), dp(8), dp(3));
        styleName.setVisibility(View.GONE);
        root.addView(styleName, at(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 188));
        filterScroll = new HorizontalScrollView(this);
        filterScroll.setHorizontalScrollBarEnabled(false);
        filterScroll.setBackgroundColor(0xe6000000);
        filterRow = new LinearLayout(this);
        filterRow.setPadding(dp(12), dp(6), dp(12), dp(6));
        filterScroll.addView(filterRow);
        filterScroll.setVisibility(View.GONE);
        root.addView(filterScroll, at(-1, 68, Gravity.BOTTOM, 0, 0, 0, 114));

        buildMenu(root);
        setContentView(root);

        flash.setOnClickListener(v -> nextFlash());
        chevron.setOnClickListener(v -> showMenu(menu.getVisibility() != View.VISIBLE));
        live.setOnClickListener(v -> toggleLive());
        shutter.setOnClickListener(v -> press());
        flip.setOnClickListener(v -> {
            if (busy || recording != null || panorama != null) return;
            stopTimer();
            showFilters(false);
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
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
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
        GradientDrawable panel = rounded(0xd92c2c2e, 36);
        panel.setStroke(1, 0x55ffffff);
        menu.setBackground(panel);
        menu.setPadding(dp(8), dp(14), dp(8), dp(10));
        exposure = new SeekBar(this);
        exposure.setVisibility(View.GONE);
        menu.addView(exposure);
        LinearLayout first = new LinearLayout(this), second = new LinearLayout(this);
        flashIcon = new Icon(this, Icon.FLASH);
        liveIcon = new Icon(this, Icon.LIVE);
        timerIcon = new Icon(this, Icon.TIMER);
        Icon exposureIcon = new Icon(this, Icon.EXPOSURE);
        Icon styleIcon = new Icon(this, Icon.FILTERS);
        Icon ratioIcon = new Icon(this, Icon.ASPECT);
        option(first, flashIcon, "FLASH", v -> nextFlash());
        option(first, liveIcon, "LIVE", v -> toggleLive());
        timerLabel = option(first, timerIcon, "TIMER", v -> {
            timer = timer == 0 ? 3 : timer == 3 ? 10 : 0;
            timerLabel.setText(timer == 0 ? "TIMER" : timer + " S");
            timerIcon.state(timer != 0, false);
        });
        option(second, exposureIcon, "EXPOSICIÓN", v -> exposure.setVisibility(
                exposure.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        option(second, styleIcon, "ESTILOS", v -> {
            showMenu(false);
            showFilters(true);
        });
        ratioLabel = option(second, ratioIcon, "4:3", v -> {
            if (busy || recording != null || panorama != null) return;
            wide = !wide;
            ratioLabel.setText(wide ? "16:9" : "4:3");
            startCamera();
        });
        menu.addView(first);
        menu.addView(second);
        menu.setVisibility(View.GONE);
        root.addView(menu, at(-1, -2, Gravity.BOTTOM, 14, 0, 14, 16));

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

    private TextView option(LinearLayout row, Icon icon, String name, View.OnClickListener action) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.setPadding(0, dp(8), 0, dp(8));
        icon.setBackground(circle(0x80000000));
        column.addView(icon, new LinearLayout.LayoutParams(dp(60), dp(60)));
        TextView label = text(name, 11, Color.WHITE);
        label.setPadding(0, dp(6), 0, 0);
        column.addView(label);
        icon.setOnClickListener(action);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        return label;
    }

    private void toggleLive() {
        if (busy || recording != null || panorama != null) return;
        if (mode != PHOTO) {
            status.setText("Live solo funciona en FOTO");
            return;
        }
        liveOn = !liveOn;
        live.state(liveOn, !liveOn);
        liveIcon.state(liveOn, !liveOn);
        status.setText(liveOn ? "LIVE" : "");
        startCamera();
    }

    /** Foto mientras se graba, si el celular lo permite. */
    private void snapshot() {
        if (capture == null) return;
        ImageCapture.OutputFileOptions options = new ImageCapture.OutputFileOptions.Builder(
                getContentResolver(), MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                imageValues("foto")).build();
        capture.takePicture(options, getMainExecutor(), new ImageCapture.OnImageSavedCallback() {
            @Override
            public void onImageSaved(ImageCapture.OutputFileResults results) {
                status.setText("Foto guardada");
            }

            @Override
            public void onError(ImageCaptureException e) {
                status.setText("No pude tomar la foto");
            }
        });
    }

    /** Pantalla de grabación: solo quedan pausa, detener, foto, zoom y contador. */
    private void recordingUi(boolean on) {
        int normal = on ? View.GONE : View.VISIBLE;
        modeScroll.setVisibility(normal);
        thumb.setVisibility(normal);
        flip.setVisibility(normal);
        quality.setVisibility(normal);
        flash.setVisibility(normal);
        pause.setVisibility(on ? View.VISIBLE : View.GONE);
        snap.setVisibility(on && capture != null ? View.VISIBLE : View.GONE);
        clock.setAlpha(1f);
        paused = false;
    }

    private void showMenu(boolean show) {
        if (show) showFilters(false);
        menu.setVisibility(show ? View.VISIBLE : View.GONE);
        chevron.state(show, false);
    }

    private void showFilters(boolean show) {
        if (show && (mode != PHOTO && mode != PORTRAIT)) return;
        if (show) {
            showMenu(false);
            Bitmap frame = preview.getBitmap();
            if (frame == null) return;
            int side = Math.min(frame.getWidth(), frame.getHeight());
            Bitmap square = Bitmap.createScaledBitmap(Bitmap.createBitmap(frame,
                    (frame.getWidth() - side) / 2, (frame.getHeight() - side) / 2, side, side),
                    dp(56), dp(56), true);
            filterRow.removeAllViews();
            for (int i = 0; i < STYLES.length; i++) {
                final int k = i;
                ImageView v = new ImageView(this);
                v.setImageBitmap(square);
                v.setColorFilter(new ColorMatrixColorFilter(styleMatrix(i)));
                v.setPadding(dp(2), dp(2), dp(2), dp(2));
                v.setBackgroundColor(i == style ? Color.WHITE : Color.TRANSPARENT);
                v.setOnClickListener(x -> {
                    style = k;
                    applyStylePreview();
                    for (int j = 0; j < filterRow.getChildCount(); j++)
                        filterRow.getChildAt(j).setBackgroundColor(j == k ? Color.WHITE : Color.TRANSPARENT);
                    styleName.setText(STYLES[k]);
                });
                filterRow.addView(v, new LinearLayout.LayoutParams(dp(56), dp(56)));
            }
            styleName.setText(STYLES[style]);
        }
        filterScroll.setVisibility(show ? View.VISIBLE : View.GONE);
        styleName.setVisibility(show ? View.VISIBLE : View.GONE);
        zoomRow.setVisibility(show ? View.GONE : View.VISIBLE);
    }

    private void dragZoom(View pill, float value) {
        final float[] start = new float[2];
        final boolean[] dragging = new boolean[1];
        pill.setOnTouchListener((v, e) -> {
            if (camera == null) return true;
            ZoomState z = camera.getCameraInfo().getZoomState().getValue();
            if (z == null) return true;
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                start[0] = e.getRawX();
                start[1] = z.getZoomRatio();
                dragging[0] = false;
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                float moved = start[0] - e.getRawX();
                if (Math.abs(moved) > dp(8) && !dragging[0]) {
                    dragging[0] = true;
                    wheel.setVisibility(View.VISIBLE);
                }
                if (dragging[0]) {
                    float max = Math.min(8, z.getMaxZoomRatio());
                    float r = Math.max(z.getMinZoomRatio(), Math.min(max,
                            start[1] * (float) Math.exp(moved / dp(150))));
                    zoom(r);
                    wheel.set(r, z.getMinZoomRatio(), max);
                }
            } else {
                if (!dragging[0] && e.getAction() == MotionEvent.ACTION_UP) zoom(value);
                wheel.setVisibility(View.GONE);
            }
            return true;
        });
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
                        flash.state(flashMode == ImageCapture.FLASH_MODE_ON, flashMode == ImageCapture.FLASH_MODE_OFF);
        flashIcon.state(flashMode == ImageCapture.FLASH_MODE_ON, flashMode == ImageCapture.FLASH_MODE_OFF);
        if (capture != null) capture.setFlashMode(flashMode);
        torch(recording != null);
    }

    private ColorMatrix styleMatrix(int k) {
        // saturación, contraste y tono cálido/frío de cada filtro
        float[][] f = {{1, 1, 0}, {1.35f, 1.08f, 0}, {1.3f, 1.08f, 0.08f}, {1.3f, 1.08f, -0.08f},
                {0.85f, 1.3f, 0}, {0.85f, 1.3f, 0.09f}, {0.85f, 1.3f, -0.09f},
                {0, 1, 0}, {0, 0.85f, 0}, {0, 1.45f, 0}};
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(f[k][0]);
        float c = f[k][1], t = 128 * (1 - c), warm = f[k][2];
        m.postConcat(new ColorMatrix(new float[]{
                c * (1 + warm), 0, 0, 0, t,
                0, c, 0, 0, t,
                0, 0, c * (1 - warm), 0, t,
                0, 0, 0, 1, 0}));
        return m;
    }

    private void applyStylePreview() {
        int shown = mode == PHOTO || mode == PORTRAIT ? style : 0;
        Paint paint = new Paint();
        if (shown != 0) paint.setColorFilter(new ColorMatrixColorFilter(styleMatrix(shown)));
        preview.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    private boolean isVideo() {
        return mode <= VIDEO;
    }

    private void highlightMode() {
        for (int i = 0; i < NAMES.length; i++) modes[i].setTextColor(i == mode ? YELLOW : Color.WHITE);
        View m = modes[mode];
        modeScroll.smoothScrollTo(m.getLeft() + m.getWidth() / 2 - modeScroll.getWidth() / 2, 0);
    }

    private void setMode(int value) {
        if (busy || recording != null || panorama != null || value == mode) return;
        stopTimer();
        showMenu(false);
        showFilters(false);
        mode = value;
        highlightMode();
        applyStylePreview();
        core.setColor(isVideo() ? Color.RED : Color.WHITE);
        chevron.setVisibility(isVideo() ? View.GONE : View.VISIBLE);
        live.setVisibility(mode == PHOTO ? View.VISIBLE : View.GONE);
        clock.setVisibility(isVideo() ? View.VISIBLE : View.GONE);
        clock.setText("00:00:00");
        quality.setVisibility(isVideo() ? View.VISIBLE : View.GONE);
        quality.setText(lowEnd ? "SD · 30" : "HD · 30");
        status.setText(mode == PORTRAIT ? "Enfoca a una persona"
                : mode == PANO ? "Toca y gira despacio hacia la derecha"
                : mode == SLOW ? "Velocidad 0,5× sin sonido" : mode == TIMELAPSE ? "Velocidad 8×" : "");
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
                if (menu.getVisibility() == View.VISIBLE) showMenu(false);
                else if (filterScroll.getVisibility() == View.VISIBLE) showFilters(false);
                else focus(e.getX(), e.getY());
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (pinch.isInProgress() || Math.abs(vx) < Math.abs(vy) || Math.abs(vx) < dp(300)) return false;
                setMode(Math.max(TIMELAPSE, Math.min(PANO, mode + (vx < 0 ? 1 : -1))));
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
        showMenu(false);
        showFilters(false);
        if (panorama != null) finishPanorama();
        else if (seconds > 0) stopTimer();
        else if (recording != null) toggleVideo();
        else if (timer > 0 && !busy) {
            seconds = timer;
            tick();
        } else shoot();
    }

    private void shoot() {
        if (isVideo()) toggleVideo();
        else if (mode == PANO) startPanorama();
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
        if (panorama != null) finishPanorama();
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
        int active = r < 1 ? 0 : r < 2 ? 1 : r < 3 ? 2 : 3;
        for (int k = 0; k < 4; k++) {
            zoomPills[k].setTextColor(k == active ? YELLOW : Color.WHITE);
            zoomPills[k].setText(k == active ? ZoomWheel.label(r) + "×" : ZoomWheel.label(zoomValues[k]));
        }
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
                if (isVideo()) {
                    Recorder recorder = new Recorder.Builder().setQualitySelector(QualitySelector.from(
                            lowEnd ? Quality.SD : Quality.HD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build();
                    video = VideoCapture.withOutput(recorder);
                    ImageCapture still = new ImageCapture.Builder().setResolutionSelector(ratio).build();
                    try {
                        camera = provider.bindToLifecycle(this, lens, p, video, still);
                        capture = still;
                    } catch (IllegalArgumentException unsupported) {
                        camera = provider.bindToLifecycle(this, lens, p, video);
                    }
                } else {
                    capture = new ImageCapture.Builder()
                            .setResolutionSelector(ratio)
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                            .setFlashMode(flashMode).build();
                    if (liveOn && mode == PHOTO) {
                        VideoCapture<Recorder> clip = VideoCapture.withOutput(new Recorder.Builder()
                                .setQualitySelector(QualitySelector.from(Quality.SD,
                                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build());
                        try {
                            camera = provider.bindToLifecycle(this, lens, p, capture, clip);
                            video = clip;
                        } catch (IllegalArgumentException unsupported) {
                            liveOn = false;
                            live.state(false, true);
                            liveIcon.state(false, true);
                            status.setText("Tu celular no permite Live");
                            camera = provider.bindToLifecycle(this, lens, p, capture);
                        }
                    } else camera = provider.bindToLifecycle(this, lens, p, capture);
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
        if (liveOn && mode == PHOTO && video != null) recordLive();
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

    private void recordLive() {
        if (liveClip != null) return;
        ContentValues values = new ContentValues();
        values.put(MediaStore.Video.Media.DISPLAY_NAME, "live_" + System.currentTimeMillis() + ".mp4");
        values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CamaraIA");
        Recording clip = video.getOutput().prepareRecording(this, new MediaStoreOutputOptions.Builder(
                getContentResolver(), MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
                .setContentValues(values).build()).start(getMainExecutor(), event -> {
            if (event instanceof VideoRecordEvent.Finalize) liveClip = null;
        });
        liveClip = clip;
        preview.postDelayed(clip::stop, 2000);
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
        if (mode == VIDEO && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED)
            pending.withAudioEnabled();
        final int recorded = mode;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        core.setCornerRadius(dp(8));
        core.setShape(GradientDrawable.RECTANGLE);
        torch(true);
        recordingUi(true);
        recording = pending.start(getMainExecutor(), event -> {
            if (event instanceof VideoRecordEvent.Status) {
                long sec = event.getRecordingStats().getRecordedDurationNanos() / 1_000_000_000L;
                clock.setText(String.format(Locale.US, "%02d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60));
                clock.setBackground(rounded(Color.RED, 4));
            } else if (event instanceof VideoRecordEvent.Finalize) {
                VideoRecordEvent.Finalize end = (VideoRecordEvent.Finalize) event;
                recording = null;
                clock.setBackground(null);
                recordingUi(false);
                core.setShape(GradientDrawable.OVAL);
                torch(false);
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                Uri uri = end.getOutputResults().getOutputUri();
                if (Uri.EMPTY.equals(uri)) status.setText("No se guardó el video");
                else if (recorded != VIDEO) changeSpeed(uri, recorded == SLOW ? 0.5f : 8f);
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
        paint.setColorFilter(new ColorMatrixColorFilter(styleMatrix(style)));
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

    private void changeSpeed(Uri source, float speed) {
        setBusy(true);
        status.setText("Procesando video...");
        File temp = new File(getCacheDir(), "velocidad.mp4");
        temp.delete();
        Speed.change(this, source, speed, temp, ok -> new Thread(() -> {
            Uri result = null;
            if (ok) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.DISPLAY_NAME, "video_" + System.currentTimeMillis() + ".mp4");
                v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
                v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CamaraIA");
                result = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
                try (OutputStream o = getContentResolver().openOutputStream(result);
                     InputStream in = new FileInputStream(temp)) {
                    byte[] buffer = new byte[65536];
                    for (int n; (n = in.read(buffer)) > 0; ) o.write(buffer, 0, n);
                    getContentResolver().delete(source, null, null);
                } catch (Exception e) {
                    getContentResolver().delete(result, null, null);
                    result = null;
                }
            }
            temp.delete();
            Uri done = result;
            runOnUiThread(() -> {
                saved(done != null ? done : source, "video/*");
                finishPortrait(done != null ? "Video guardado" : "Se guardó a velocidad normal");
            });
        }).start());
    }

    private void startPanorama() {
        if (busy) return;
        panorama = new Panorama();
        core.setShape(GradientDrawable.RECTANGLE);
        core.setCornerRadius(dp(8));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        status.setText("Gira despacio → y toca para terminar");
        grabFrame();
    }

    private void grabFrame() {
        if (panorama == null) return;
        Bitmap frame = preview.getBitmap();
        if (frame != null) {
            // Tamaño reducido para no agotar la memoria
            float k = Math.min(1f, 960f / frame.getHeight());
            frame = Bitmap.createScaledBitmap(frame, (int) (frame.getWidth() * k),
                    (int) (frame.getHeight() * k), true);
            if (!panorama.add(frame)) {
                finishPanorama();
                return;
            }
        }
        preview.postDelayed(this::grabFrame, 200);
    }

    private void finishPanorama() {
        Bitmap out = panorama.result();
        panorama = null;
        core.setShape(GradientDrawable.OVAL);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (out == null) return;
        try {
            Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, imageValues("panoramica"));
            try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                out.compress(Bitmap.CompressFormat.JPEG, 95, o);
            }
            saved(uri, "image/*");
            status.setText("Panorámica guardada");
        } catch (Exception e) {
            status.setText("No pude guardar la panorámica");
        }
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
