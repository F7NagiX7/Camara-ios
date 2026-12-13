package com.caleb.camaraia;

import android.app.Activity;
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

import java.io.OutputStream;

public class MainActivity extends Activity {
    private static final int PICK = 1, CAMERA = 2;
    private ImageView view;
    private TextView status;
    private Button pick, shoot, enhance, compare, save;
    private Bitmap original, improved;
    private Uri cameraUri;
    private boolean lowEnd, busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);
        lowEnd = mem.totalMem < 3L * 1024 * 1024 * 1024;
        if (state != null) cameraUri = state.getParcelable("uri");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(24, 24, 24, 24);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        status.setText(lowEnd ? "Modo ligero. Elige una foto." : "Elige una foto.");
        root.addView(status);

        view = new ImageView(this);
        root.addView(view, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout row1 = new LinearLayout(this);
        pick = button(row1, "Galería");
        shoot = button(row1, "Cámara");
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
        shoot.setOnClickListener(v -> openCamera());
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
        enhance.setEnabled(!busy && original != null);
        compare.setEnabled(!busy && improved != null);
        save.setEnabled(!busy && improved != null);
    }

    private Uri newImage(String name) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, name + "_" + System.currentTimeMillis() + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CamaraIA");
        return getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
    }

    private void openCamera() {
        try {
            cameraUri = newImage("foto");
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, cameraUri);
            startActivityForResult(i, CAMERA);
        } catch (Exception e) {
            status.setText("No pude abrir la cámara.");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putParcelable("uri", cameraUri);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (res != RESULT_OK) {
            if (req == CAMERA && cameraUri != null) getContentResolver().delete(cameraUri, null, null);
            return;
        }
        Uri uri = req == CAMERA ? cameraUri : (data == null ? null : data.getData());
        if (uri != null) load(uri);
    }

    private void load(Uri uri) {
        // Límite de entrada: la IA trabaja sobre esto y entrega el doble.
        final int max = lowEnd ? 384 : 1024;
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
                    finishAi("Listo: " + out.getWidth() + "x" + out.getHeight());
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
            Uri uri = newImage("mejorada");
            try (OutputStream o = getContentResolver().openOutputStream(uri)) {
                improved.compress(Bitmap.CompressFormat.JPEG, 95, o);
            }
            status.setText("Guardada en Pictures/CamaraIA");
        } catch (Exception e) {
            status.setText("No pude guardar.");
        }
    }
}
