package com.caleb.camaraia;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.PowerManager;
import android.util.Range;
import android.util.Size;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Informe de lo que el celular declara a través de Camera2. */
final class Diagnostics {
    static String camera2(Context context) {
        StringBuilder r = new StringBuilder();
        ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mem = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mem);
        line(r, "=== EQUIPO ===");
        line(r, "Modelo: " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ")");
        line(r, "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        line(r, "ABI: " + Arrays.toString(Build.SUPPORTED_ABIS));
        line(r, "RAM: " + mem.totalMem / 1048576 + " MB (libre " + mem.availMem / 1048576 + ")");
        line(r, "Memoria por app: " + am.getMemoryClass() + " / " + am.getLargeMemoryClass() + " MB");
        line(r, "Android Go / poca RAM: " + yes(am.isLowRamDevice()));
        line(r, "Estado térmico (0 = normal): "
                + ((PowerManager) context.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus());

        CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        try {
            String[] ids = manager.getCameraIdList();
            line(r, "\n=== CAMERA2: " + ids.length + " cámara(s) visibles ===");
            for (String id : ids) {
                try {
                    camera(r, id, manager.getCameraCharacteristics(id));
                } catch (Exception e) {
                    line(r, "Cámara " + id + ": error " + e);
                }
            }
        } catch (Exception e) {
            line(r, "No pude listar las cámaras: " + e);
        }
        return r.toString();
    }

    private static void camera(StringBuilder r, String id, CameraCharacteristics c) {
        Integer facing = c.get(CameraCharacteristics.LENS_FACING);
        line(r, "\n--- Cámara " + id + ": " + name("LENS_FACING_", facing) + " ---");
        line(r, "Nivel de hardware: "
                + name("INFO_SUPPORTED_HARDWARE_LEVEL_", c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)));
        line(r, "Sensor: " + c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) + " mm, matriz "
                + c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE));
        line(r, "Focales: " + Arrays.toString(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS))
                + " mm, aperturas " + Arrays.toString(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)));
        line(r, "Lentes físicos: " + c.getPhysicalCameraIds());

        int[] caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        line(r, "Capacidades: " + names("REQUEST_AVAILABLE_CAPABILITIES_", caps));
        boolean raw = has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW);
        boolean manualSensor = has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR);
        boolean manualColor = has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING);
        line(r, "RAW/DNG: " + yes(raw));
        line(r, "Exposición manual (ISO y tiempo): " + yes(manualSensor));
        line(r, "Color/balance manual: " + yes(manualColor));
        line(r, "Ráfaga a resolución completa: "
                + yes(has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE)));

        StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map != null) {
            sizes(r, "JPEG", map, ImageFormat.JPEG);
            sizes(r, "YUV", map, ImageFormat.YUV_420_888);
            sizes(r, "RAW_SENSOR", map, ImageFormat.RAW_SENSOR);
        }

        line(r, "ISO: " + c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE));
        Range<Long> time = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE);
        line(r, "Tiempo de exposición: " + (time == null ? "no declarado" : String.format(Locale.US,
                "%.5f a %.3f s", time.getLower() / 1e9, time.getUpper() / 1e9)));
        line(r, "Compensación EV: " + c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
                + " pasos de " + c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP));
        line(r, "Bloqueo de exposición: " + yes(Boolean.TRUE.equals(c.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE))));
        line(r, "Modos AE: " + names("CONTROL_AE_MODE_", c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)));
        line(r, "Balance de blancos: " + names("CONTROL_AWB_MODE_", c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)));
        line(r, "Bloqueo de blancos: " + yes(Boolean.TRUE.equals(c.get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE))));
        line(r, "Autofocus: " + names("CONTROL_AF_MODE_", c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)));
        line(r, "Distancia mínima de enfoque (dioptrías): "
                + c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE));
        line(r, "Reducción de ruido: " + names("NOISE_REDUCTION_MODE_",
                c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)));
        line(r, "Nitidez (edge): " + names("EDGE_MODE_", c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)));
        line(r, "Curva de tonos: " + names("TONEMAP_MODE_", c.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES)));
        int[] scenes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES);
        line(r, "Escenas: " + names("CONTROL_SCENE_MODE_", scenes));
        line(r, "Escena HDR en Camera2: " + yes(has(scenes, CameraMetadata.CONTROL_SCENE_MODE_HDR)));
        line(r, "Estabilización óptica: " + names("LENS_OPTICAL_STABILIZATION_MODE_",
                c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)));
        line(r, "Estabilización de video: " + names("CONTROL_VIDEO_STABILIZATION_MODE_",
                c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)));
        line(r, "Flash: " + yes(Boolean.TRUE.equals(c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))));
        if (Build.VERSION.SDK_INT >= 30)
            line(r, "Rango de zoom: " + c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE));
        line(r, "Zoom digital máximo: " + c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM));
    }

    private static void sizes(StringBuilder r, String label, StreamConfigurationMap map, int format) {
        List<Size> all = new ArrayList<>();
        Size[] normal = map.getOutputSizes(format), high = map.getHighResolutionOutputSizes(format);
        if (normal != null) Collections.addAll(all, normal);
        if (high != null) Collections.addAll(all, high);
        if (all.isEmpty()) {
            line(r, label + ": no disponible");
            return;
        }
        Size best = Collections.max(all, (a, b) -> Long.compare(
                (long) a.getWidth() * a.getHeight(), (long) b.getWidth() * b.getHeight()));
        long ns = map.getOutputMinFrameDuration(format, best);
        line(r, String.format(Locale.US, "%s máximo: %s (%.1f MP)%s", label, best,
                best.getWidth() * (double) best.getHeight() / 1e6,
                ns > 0 ? String.format(Locale.US, ", hasta %.1f fps", 1e9 / ns) : ""));
    }

    /** Traduce un valor numérico de Camera2 a su nombre oficial. */
    private static String name(String prefix, Integer value) {
        if (value == null) return "no declarado";
        for (Field f : CameraMetadata.class.getFields()) {
            try {
                if (f.getName().startsWith(prefix) && f.getInt(null) == value)
                    return f.getName().substring(prefix.length());
            } catch (Exception ignored) {
            }
        }
        return String.valueOf(value);
    }

    private static String names(String prefix, int[] values) {
        if (values == null || values.length == 0) return "no declarado";
        List<String> out = new ArrayList<>();
        for (int v : values) out.add(name(prefix, v));
        return String.join(", ", out);
    }

    private static boolean has(int[] values, int wanted) {
        if (values != null) for (int v : values) if (v == wanted) return true;
        return false;
    }

    static String yes(boolean b) {
        return b ? "SÍ" : "NO";
    }

    static void line(StringBuilder r, String s) {
        r.append(s).append('\n');
    }
}
