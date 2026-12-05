package com.cloudnest.app;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Recursively lists only files under a SAF tree URI explicitly granted by the user. */
final class DocumentTreeScanner {
    private static final int MAX_DEPTH = 24;
    private static final int MAX_FILES = 10000;
    private static final String[] COLUMNS = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
    };

    static final class Entry {
        final Uri uri;
        final String documentId;
        final String name;
        final String mimeType;
        final long size;
        final long modified;

        Entry(Uri uri, String documentId, String name, String mimeType, long size, long modified) {
            this.uri = uri; this.documentId = documentId; this.name = name;
            this.mimeType = mimeType; this.size = size; this.modified = modified;
        }

        String fingerprint() {
            return size + ":" + modified + ":" + mimeType;
        }
    }

    private DocumentTreeScanner() { }

    static List<Entry> scan(Context context, Uri treeUri) throws Exception {
        ArrayList<Entry> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        String root = DocumentsContract.getTreeDocumentId(treeUri);
        scanChildren(context, treeUri, root, 0, visited, result);
        return result;
    }

    private static void scanChildren(Context context, Uri treeUri, String parentId, int depth,
                                     Set<String> visited, ArrayList<Entry> result) throws Exception {
        if (depth > MAX_DEPTH || result.size() >= MAX_FILES || !visited.add(parentId)) return;
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId);
        try (Cursor cursor = context.getContentResolver().query(childrenUri, COLUMNS, null, null, null)) {
            if (cursor == null) return;
            int idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int typeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE);
            int sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
            int modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            while (cursor.moveToNext() && result.size() < MAX_FILES) {
                String id = idCol < 0 ? "" : cursor.getString(idCol);
                if (id == null || id.isEmpty()) continue;
                String name = nameCol < 0 ? "ফাইল" : cursor.getString(nameCol);
                if (name == null || name.startsWith(".")) continue;
                String mimeType = typeCol < 0 ? "application/octet-stream" : cursor.getString(typeCol);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)) {
                    scanChildren(context, treeUri, id, depth + 1, visited, result);
                } else {
                    long size = sizeCol < 0 || cursor.isNull(sizeCol) ? -1 : cursor.getLong(sizeCol);
                    long modified = modifiedCol < 0 || cursor.isNull(modifiedCol) ? 0 : cursor.getLong(modifiedCol);
                    result.add(new Entry(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), id,
                            name, mimeType == null ? "application/octet-stream" : mimeType, size, modified));
                }
            }
        }
    }
}
