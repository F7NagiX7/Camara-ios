package com.caleb.camaraia;

import android.content.Context;
import android.net.Uri;

import androidx.media3.common.MediaItem;
import androidx.media3.effect.FrameDropEffect;
import androidx.media3.effect.SpeedChangeEffect;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;

import com.google.common.collect.ImmutableList;

import java.io.File;

/** Cambia la velocidad de un video ya grabado (cámara lenta y time-lapse). */
final class Speed {
    interface Done { void finished(boolean ok); }

    static void change(Context context, Uri in, float speed, File out, Done done) {
        EditedMediaItem item = new EditedMediaItem.Builder(MediaItem.fromUri(in))
                .setRemoveAudio(true)
                .setEffects(new Effects(ImmutableList.of(), ImmutableList.of(
                        new SpeedChangeEffect(speed), FrameDropEffect.createDefaultFrameDropEffect(30))))
                .build();
        new Transformer.Builder(context).addListener(new Transformer.Listener() {
            @Override
            public void onCompleted(Composition composition, ExportResult result) {
                done.finished(true);
            }

            @Override
            public void onError(Composition composition, ExportResult result, ExportException e) {
                done.finished(false);
            }
        }).build().start(item, out.getAbsolutePath());
    }
}
