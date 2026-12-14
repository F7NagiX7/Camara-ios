package com.caleb.camaraia;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.camera.core.CameraInfo;
import androidx.camera.core.CameraSelector;
import androidx.camera.extensions.ExtensionMode;
import androidx.camera.extensions.ExtensionsManager;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.Quality;
import androidx.camera.video.QualitySelector;

import com.google.common.util.concurrent.ListenableFuture;

/** Pantalla de diagnóstico (se abre manteniendo presionada la flechita). */
public class DiagnosticActivity extends ComponentActivity {
    private TextView view;
    private String report = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        LinearLayout buttons = new LinearLayout(this);
        Button copy = new Button(this), share = new Button(this);
        copy.setText("Copiar");
        share.setText("Compartir");
        buttons.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(share, new LinearLayout.LayoutParams(0, -2, 1));
        Button lab = new Button(this);
        lab.setText("Laboratorio");
        lab.setOnClickListener(v -> startActivity(new Intent(this, LabActivity.class)));
        buttons.addView(lab, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(buttons);
        view = new TextView(this);
        view.setTextIsSelectable(true);
        view.setPadding(24, 24, 24, 24);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(view);
        root.addView(scroll);
        setContentView(root);

        copy.setOnClickListener(v -> ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("Diagnóstico", report)));
        share.setOnClickListener(v -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), "Compartir diagnóstico")));

        show(Diagnostics.camera2(this));
        cameraX();
    }

    private void show(String text) {
        report += text;
        view.setText(report);
    }

    private void cameraX() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                StringBuilder r = new StringBuilder("\n=== CAMERAX ===\n");
                Diagnostics.line(r, "Cámaras utilizables: " + provider.getAvailableCameraInfos().size());
                for (CameraInfo info : provider.getAvailableCameraInfos()) {
                    StringBuilder q = new StringBuilder();
                    for (Quality quality : QualitySelector.getSupportedQualities(info))
                        q.append(quality == Quality.UHD ? "4K " : quality == Quality.FHD ? "1080p "
                                : quality == Quality.HD ? "720p " : "480p ");
                    Diagnostics.line(r, "Video (" + info.getLensFacing() + "): " + q);
                }
                show(r.toString());
                extensions(provider);
            } catch (Exception e) {
                show("\nCameraX falló: " + e + "\n");
            }
        }, getMainExecutor());
    }

    private void extensions(ProcessCameraProvider provider) {
        ListenableFuture<ExtensionsManager> future = ExtensionsManager.getInstanceAsync(this, provider);
        future.addListener(() -> {
            try {
                ExtensionsManager manager = future.get();
                StringBuilder r = new StringBuilder("\n=== PROCESADO DEL FABRICANTE (Extensions) ===\n");
                int[] modes = {ExtensionMode.AUTO, ExtensionMode.HDR, ExtensionMode.NIGHT,
                        ExtensionMode.BOKEH, ExtensionMode.FACE_RETOUCH};
                String[] names = {"Automático", "HDR", "Noche", "Retrato", "Retoque de rostro"};
                CameraSelector[] lenses = {CameraSelector.DEFAULT_BACK_CAMERA,
                        CameraSelector.DEFAULT_FRONT_CAMERA};
                String[] sides = {"Trasera", "Frontal"};
                for (int s = 0; s < 2; s++) {
                    if (!provider.hasCamera(lenses[s])) continue;
                    Diagnostics.line(r, sides[s] + ":");
                    for (int i = 0; i < modes.length; i++)
                        Diagnostics.line(r, "  " + names[i] + ": " + Diagnostics.yes(
                                manager.isExtensionAvailable(lenses[s], modes[i])));
                }
                show(r + "\n=== FIN ===\n");
            } catch (Exception e) {
                show("\nExtensions no disponible: " + e + "\n=== FIN ===\n");
            }
        }, getMainExecutor());
    }
}
