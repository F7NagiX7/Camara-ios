package com.caleb.camaraia;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import androidx.exifinterface.media.ExifInterface;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Nombres, carpetas y escritura de archivos en la galería. */
final class MediaSaver {
    static final Uri IMAGES = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
    static final Uri VIDEOS = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;

    private static final String[] EXIF = {ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH, ExifInterface.TAG_FLASH, ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF};

    static ContentValues image(String name) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, name + "_" + System.currentTimeMillis() + ".jpg");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CamaraIA");
        return v;
    }

    static ContentValues video(String name) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, name + "_" + System.currentTimeMillis() + ".mp4");
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/CamaraIA");
        return v;
    }

    /** Guarda un JPEG nuevo; nunca toca el original. Copia los datos de la toma si hay origen. */
    static Uri saveJpeg(ContentResolver resolver, Bitmap bitmap, String name, Uri source)
            throws IOException {
        Uri uri = resolver.insert(IMAGES, image(name));
        if (uri == null) throw new IOException("sin destino");
        try {
            try (OutputStream o = resolver.openOutputStream(uri)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 97, o)) throw new IOException("JPEG");
            }
        } catch (IOException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        if (source != null) copyExif(resolver, source, uri);
        return uri;
    }

    private static void copyExif(ContentResolver resolver, Uri from, Uri to) {
        try (InputStream in = resolver.openInputStream(from);
             ParcelFileDescriptor out = resolver.openFileDescriptor(to, "rw")) {
            ExifInterface a = new ExifInterface(in);
            ExifInterface b = new ExifInterface(out.getFileDescriptor());
            for (String tag : EXIF) {
                String value = a.getAttribute(tag);
                if (value != null) b.setAttribute(tag, value);
            }
            b.saveAttributes();
        } catch (Exception ignored) {
            // La imagen ya está guardada; solo faltan los datos de la toma.
        }
    }
}
