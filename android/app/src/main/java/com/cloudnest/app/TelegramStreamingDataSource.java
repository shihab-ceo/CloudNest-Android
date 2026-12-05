package com.cloudnest.app;

import android.net.Uri;

import androidx.media3.common.C;
import androidx.media3.datasource.BaseDataSource;
import androidx.media3.datasource.DataSpec;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.RandomAccessFile;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Reads the available TDLib byte range and requests the next range on demand. */
final class TelegramStreamingDataSource extends BaseDataSource {
    private static final int MAX_READ_BYTES = 128 * 1024;
    private static final long STATE_WAIT_MS = 1000;
    private static final long TOTAL_WAIT_MS = 180_000;

    private final TelegramSession session;
    private final int fileId;
    private final long declaredSize;
    private volatile boolean closed;
    private Uri uri;
    private long position;
    private long bytesRemaining;
    private boolean remainingKnown;

    TelegramStreamingDataSource(TelegramSession session, int fileId, long declaredSize) {
        super(true);
        this.session = session;
        this.fileId = fileId;
        this.declaredSize = declaredSize;
    }

    @Override public long open(DataSpec dataSpec) throws IOException {
        uri = dataSpec.uri;
        position = dataSpec.position;
        long totalSize = declaredSize;
        TdlibClient.FileState state = session.getFileState(fileId);
        if (state != null && state.size > 0) totalSize = state.size;
        if (totalSize > 0 && position > totalSize) throw new IOException("Video seek is beyond the file size");
        remainingKnown = dataSpec.length != C.LENGTH_UNSET || totalSize > 0;
        bytesRemaining = dataSpec.length != C.LENGTH_UNSET ? dataSpec.length
                : (totalSize > 0 ? Math.max(0, totalSize - position) : C.LENGTH_UNSET);
        transferInitializing(dataSpec);
        closed = false;
        if (!(state != null && state.complete && totalSize > 0 && position == totalSize)) {
            try {
                session.awaitFileRange(fileId, position, STATE_WAIT_MS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Video source initialization was interrupted");
            }
        }
        transferStarted(dataSpec);
        return bytesRemaining;
    }

    @Override public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) return 0;
        if (closed) throw new InterruptedIOException("Video source was closed");
        if (remainingKnown && bytesRemaining == 0) return C.RESULT_END_OF_INPUT;
        long deadline = android.os.SystemClock.elapsedRealtime() + TOTAL_WAIT_MS;
        while (!closed) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Video read was interrupted");
            TdlibClient.FileState knownState = session.getFileState(fileId);
            long knownSize = knownState != null && knownState.size > 0 ? knownState.size : declaredSize;
            if (knownState != null && knownState.complete && knownSize > 0 && position >= knownSize) {
                return C.RESULT_END_OF_INPUT;
            }
            TdlibClient.FileState state;
            try {
                state = session.awaitFileRange(fileId, position, STATE_WAIT_MS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("Video read was interrupted");
            }
            if (state != null) {
                if (!state.error.isEmpty()) throw new IOException(state.error);
                long totalSize = state.size > 0 ? state.size : declaredSize;
                if (state.complete && totalSize <= 0 && state.path != null && !state.path.isEmpty()) {
                    totalSize = new File(state.path).length();
                }
                if (state.complete && totalSize > 0 && position >= totalSize) return C.RESULT_END_OF_INPUT;
                long availableStart = state.complete ? 0 : state.downloadOffset;
                long availableEnd = state.complete ? totalSize : state.downloadOffset + state.downloadedPrefixSize;
                if (state.path != null && !state.path.isEmpty() && position >= availableStart && position < availableEnd) {
                    int copied = readAvailableRange(state, buffer, offset, length, availableEnd, totalSize);
                    if (copied > 0) {
                        position += copied;
                        if (remainingKnown && bytesRemaining > 0) bytesRemaining -= copied;
                        bytesTransferred(copied);
                        return copied;
                    }
                }
            }
            if (android.os.SystemClock.elapsedRealtime() >= deadline) throw new IOException("Telegram video data timed out");
        }
        throw new InterruptedIOException("Video source was closed");
    }

    private int readAvailableRange(TdlibClient.FileState state, byte[] buffer, int offset, int length,
                                   long availableEnd, long totalSize) throws IOException {
        File local = new File(state.path);
        if (!local.isFile()) return 0;
        long maxAvailable = availableEnd - position;
        if (maxAvailable <= 0) return 0;
        int wanted = (int) Math.min(Math.min(length, MAX_READ_BYTES), maxAvailable);
        long localPosition;
        if (state.complete || state.downloadOffset == 0 || local.length() >= availableEnd) {
            localPosition = position;
        } else {
            localPosition = position - state.downloadOffset;
        }
        if (localPosition < 0 || localPosition >= local.length()) return 0;
        wanted = (int) Math.min(wanted, local.length() - localPosition);
        if (wanted <= 0) return 0;
        try (RandomAccessFile input = new RandomAccessFile(local, "r")) {
            input.seek(localPosition);
            int count = input.read(buffer, offset, wanted);
            if (count < 0 && state.complete && totalSize > position) throw new IOException("Downloaded Telegram file ended unexpectedly");
            return Math.max(0, count);
        }
    }

    @Override public Uri getUri() { return uri; }

    @Override public Map<String, List<String>> getResponseHeaders() { return Collections.emptyMap(); }

    @Override public void close() {
        closed = true;
        if (uri != null) {
            uri = null;
            transferEnded();
        }
    }
}
