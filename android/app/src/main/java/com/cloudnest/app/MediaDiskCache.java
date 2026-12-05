package com.cloudnest.app;

import java.io.File;
import java.util.Arrays;
import java.util.Comparator;

/** Best-effort age and size limits for disposable preview and opened-media caches. */
final class MediaDiskCache {
    private MediaDiskCache() { }

    static void prune(File directory, long maximumBytes, long maximumAgeMillis, File preserve) {
        if (directory == null || !directory.isDirectory()) return;
        File[] files = directory.listFiles(File::isFile);
        if (files == null || files.length == 0) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        long total = 0;
        for (File file : files) total += Math.max(0, file.length());
        long now = System.currentTimeMillis();
        String preservePath = preserve == null ? "" : preserve.getAbsolutePath();
        for (File file : files) {
            if (file.getAbsolutePath().equals(preservePath)) continue;
            boolean expired = maximumAgeMillis > 0 && file.lastModified() > 0
                    && now - file.lastModified() > maximumAgeMillis;
            if (expired || total > maximumBytes) {
                long length = Math.max(0, file.length());
                if (file.delete()) total = Math.max(0, total - length);
            }
        }
    }
}
