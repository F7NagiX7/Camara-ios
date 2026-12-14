package com.caleb.camaraia;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.CaptureRequest;

import androidx.camera.camera2.interop.Camera2Interop;
import androidx.camera.core.ExtendableBuilder;

/** Variantes del procesamiento del fabricante que se comparan en el laboratorio. */
final class VendorModes {
    static final String[] CODES = {"A", "B", "C", "D", "E"};
    static final String[] NAMES = {"Automático (como hoy)", "Ruido, nitidez y tonos FAST",
            "Ruido, nitidez y tonos HIGH_QUALITY", "Ruido y nitidez OFF", "Escena NIGHT"};

    /** Solo se prueba lo que el equipo declara. */
    static boolean supported(int mode, CameraCharacteristics c) {
        int[] noise = c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES);
        int[] edge = c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES);
        int[] tone = c.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES);
        if (mode == 1) return has(noise, 1) && has(edge, 1) && has(tone, CameraMetadata.TONEMAP_MODE_FAST);
        if (mode == 2) return has(noise, 2) && has(edge, 2)
                && has(tone, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY);
        if (mode == 3) return has(noise, 0) && has(edge, 0);
        if (mode == 4) return has(c.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES),
                CameraMetadata.CONTROL_SCENE_MODE_NIGHT);
        return true;
    }

    static <T> void apply(ExtendableBuilder<T> builder, int mode) {
        Camera2Interop.Extender<T> e = new Camera2Interop.Extender<>(builder);
        if (mode == 1 || mode == 2) {
            // FAST = 1 y HIGH_QUALITY = 2 en ruido, nitidez y tonos
            e.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, mode);
            e.setCaptureRequestOption(CaptureRequest.EDGE_MODE, mode);
            e.setCaptureRequestOption(CaptureRequest.TONEMAP_MODE, mode);
        } else if (mode == 3) {
            e.setCaptureRequestOption(CaptureRequest.NOISE_REDUCTION_MODE, 0);
            e.setCaptureRequestOption(CaptureRequest.EDGE_MODE, 0);
        } else if (mode == 4) {
            e.setCaptureRequestOption(CaptureRequest.CONTROL_MODE,
                    CameraMetadata.CONTROL_MODE_USE_SCENE_MODE);
            e.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE,
                    CameraMetadata.CONTROL_SCENE_MODE_NIGHT);
        }
    }

    private static boolean has(int[] values, int wanted) {
        if (values != null) for (int v : values) if (v == wanted) return true;
        return false;
    }
}
