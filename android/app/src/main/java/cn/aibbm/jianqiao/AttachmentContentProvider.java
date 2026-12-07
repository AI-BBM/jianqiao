package cn.aibbm.jianqiao;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

public final class AttachmentContentProvider extends ContentProvider {
    public static final String AUTHORITY = BuildConfig.APPLICATION_ID + ".fileprovider";
    public static final String CAMERA_PATH_SEGMENT = MediaPickerHelper.CAMERA_ROUTE_PREFIX;

    public static Uri uriForFile(String safeFileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(safeFileName)
                .build();
    }

    public static Uri uriForCameraCapture(String safeFileName) {
        return new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(CAMERA_PATH_SEGMENT)
                .appendPath(safeFileName)
                .build();
    }

    public static File downloadsRoot(Context ctx) {
        File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) {
            dir = new File(ctx.getFilesDir(), "downloads");
        }
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File cameraCapturesRoot(Context ctx) {
        File dir = new File(ctx.getApplicationContext().getCacheDir(), "camera_captures");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    private static final class ResolvedTarget {
        final MediaPickerHelper.ProviderRoute route;
        final File file;

        ResolvedTarget(MediaPickerHelper.ProviderRoute route, File file) {
            this.route = route;
            this.file = file;
        }
    }

    private ResolvedTarget resolveTarget(Uri uri, boolean allowMissingCameraFile) throws FileNotFoundException {
        Context ctx = getContext();
        if (ctx == null || uri == null) {
            throw new FileNotFoundException("invalid context or uri");
        }
        List<String> segments = uri.getPathSegments();
        MediaPickerHelper.ProviderRoute route = MediaPickerHelper.parseProviderRoute(segments);
        if (route == null) {
            throw new FileNotFoundException("invalid provider route");
        }
        File root = route.getKind() == MediaPickerHelper.ProviderRouteKind.CAMERA
                ? cameraCapturesRoot(ctx)
                : downloadsRoot(ctx);
        boolean requireExisting = route.getKind() == MediaPickerHelper.ProviderRouteKind.DOWNLOADS
                || !allowMissingCameraFile;
        File target = MediaPickerHelper.resolveSafeChildFile(root, route.getFileName(), requireExisting);
        if (target == null) {
            throw new FileNotFoundException("file not accessible");
        }
        return new ResolvedTarget(route, target);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        try {
            ResolvedTarget resolved = resolveTarget(uri, true);
            File file = resolved.file;
            String[] cols = (projection != null && projection.length > 0)
                    ? projection
                    : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            MatrixCursor cursor = new MatrixCursor(cols, 1);
            Object[] row = new Object[cols.length];
            for (int i = 0; i < cols.length; i++) {
                if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                    row[i] = AttachmentShareHelper.resolveProviderDisplayName(file.getName(), null);
                } else if (OpenableColumns.SIZE.equals(cols[i])) {
                    row[i] = file.isFile() ? file.length() : 0L;
                }
            }
            cursor.addRow(row);
            return cursor;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        if (uri == null) return "application/octet-stream";
        MediaPickerHelper.ProviderRoute route = MediaPickerHelper.parseProviderRoute(uri.getPathSegments());
        if (route != null && route.getKind() == MediaPickerHelper.ProviderRouteKind.CAMERA) {
            return AttachmentShareHelper.resolveShareMimeType(route.getFileName(), "image/jpeg");
        }
        String seg = uri.getLastPathSegment();
        return AttachmentShareHelper.resolveShareMimeType(seg != null ? seg : "", null);
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        boolean writeRequested = MediaPickerHelper.isWriteMode(mode);
        ResolvedTarget resolved = resolveTarget(uri, writeRequested);
        if (!resolved.route.getWritable()) {
            if (writeRequested) {
                throw new FileNotFoundException("read-only route");
            }
            return ParcelFileDescriptor.open(resolved.file, ParcelFileDescriptor.MODE_READ_ONLY);
        }
        String safeMode = (mode != null && !mode.trim().isEmpty()) ? mode.trim() : "r";
        int pfdMode = ParcelFileDescriptor.parseMode(safeMode);
        if (writeRequested) {
            pfdMode |= ParcelFileDescriptor.MODE_CREATE;
            File parent = resolved.file.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
        }
        return ParcelFileDescriptor.open(resolved.file, pfdMode);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException("read-only provider");
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        try {
            ResolvedTarget resolved = resolveTarget(uri, true);
            if (!resolved.route.getWritable()) {
                throw new UnsupportedOperationException("read-only provider");
            }
            return (resolved.file.isFile() && resolved.file.delete()) ? 1 : 0;
        } catch (FileNotFoundException e) {
            return 0;
        }
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException("read-only provider");
    }
}
