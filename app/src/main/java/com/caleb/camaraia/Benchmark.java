package com.caleb.camaraia;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Debug;
import android.os.PowerManager;

/** Toma muestras de memoria mientras dura una prueba. */
final class Benchmark {
    private final Context context;
    private volatile boolean running;
    private volatile long peakKb, lowestFree = Long.MAX_VALUE;
    private Thread thread;

    Benchmark(Context context) {
        this.context = context;
    }

    ActivityManager.MemoryInfo memory() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        return m;
    }

    int thermal() {
        return ((PowerManager) context.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus();
    }

    String start() {
        long before = Debug.getPss();
        peakKb = before;
        lowestFree = memory().availMem;
        running = true;
        thread = new Thread(() -> {
            while (running) {
                sample();
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        thread.start();
        return "Memoria de la app antes: " + before / 1024 + " MB";
    }

    private void sample() {
        peakKb = Math.max(peakKb, Debug.getPss());
        lowestFree = Math.min(lowestFree, memory().availMem);
    }

    String stop() {
        running = false;
        if (thread != null) thread.interrupt();
        sample();
        return "Pico de la app: " + peakKb / 1024 + " MB, mínimo libre del equipo: "
                + lowestFree / 1048576 + " MB, después: " + Debug.getPss() / 1024
                + " MB, térmico: " + thermal();
    }
}
