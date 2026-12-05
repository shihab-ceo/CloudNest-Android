package com.cloudnest.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/** Copies a granted document into app-private staging and optionally makes a smaller photo copy. */
final class BackupFilePreparer {
    static final class Prepared {
        final File file;
        final String displayName;
        final String mimeType;
        Prepared(File file, String displayName, String mimeType) {
            this.file = file; this.displayName = displayName; this.mimeType = mimeType;
        }
    }

    private BackupFilePreparer() { }

    static Prepared prepare(Context context, Uri source, String originalName, String mimeType,
                            boolean storageSaver) throws Exception {
        File stagingRoot = new File(context.getFilesDir(), "cloudnest_backup_staging");
        File directory = new File(stagingRoot, UUID.randomUUID().toString());
        if (!directory.mkdirs()) throw new IllegalStateException("staging");
        String safeName = safeFileName(originalName);
        File copied = new File(directory, safeName);
        try (InputStream input = context.getContentResolver().openInputStream(source);
             OutputStream output = new FileOutputStream(copied)) {
            if (input == null) throw new IllegalStateException("source");
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } catch (Exception error) {
            copied.delete();
            throw error;
        }
        // Re-encode JPEG photographs only; converting animated or transparent formats could lose content.
        if (!storageSaver || mimeType == null || !"image/jpeg".equalsIgnoreCase(mimeType)) {
            return new Prepared(copied, originalName, mimeType);
        }

        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(copied.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return new Prepared(copied, originalName, mimeType);
        int sample = 1;
        while (Math.max(bounds.outWidth / (sample * 2), bounds.outHeight / (sample * 2)) > 2048) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap bitmap = BitmapFactory.decodeFile(copied.getAbsolutePath(), options);
        if (bitmap == null) return new Prepared(copied, originalName, mimeType);
        String baseName = safeName;
        int dot = baseName.lastIndexOf('.');
        if (dot > 0) baseName = baseName.substring(0, dot);
        File compressed = new File(directory, baseName + ".jpg");
        boolean saved;
        try (FileOutputStream output = new FileOutputStream(compressed)) {
            saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output);
        } finally {
            bitmap.recycle();
        }
        if (!saved || compressed.length() >= copied.length()) {
            compressed.delete();
            return new Prepared(copied, originalName, mimeType);
        }
        copied.delete();
        return new Prepared(compressed, baseName + ".jpg", "image/jpeg");
    }

    private static String safeFileName(String name) {
        String safe = name == null ? "backup.bin" : name.replace('/', '_').replace('\\', '_')
                .replaceAll("[\\p{Cntrl}]", "_").trim();
        if (safe.isEmpty() || ".".equals(safe) || "..".equals(safe)) return "backup.bin";
        return safe;
    }

    static void cleanup(File file) {
        if (file == null) return;
        File parent = file.getParentFile();
        file.delete();
        if (parent != null) {
            File[] children = parent.listFiles();
            if (children == null || children.length == 0) parent.delete();
        }
    }
}
