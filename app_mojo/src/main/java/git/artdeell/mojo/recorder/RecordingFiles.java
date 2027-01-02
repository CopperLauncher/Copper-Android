package git.artdeell.mojo.recorder;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;

/** Recording settings and the files they produce */
public final class RecordingFiles {
    public static final String PREF_RESOLUTION = "recorderResolution";
    public static final String PREF_MICROPHONE = "recorderMicrophone";
    public static final String PREF_GAME_SOUND = "recorderGameSound";
    public static final String PREF_AUTO_SAVE = "recorderAutoSave";

    public static final String PREF_ENCODER = "recorderEncoder";

    private static final String MIME = "video/mp4";

    private RecordingFiles() {}

    static boolean useFfmpeg(Context context) {
        return "ffmpeg".equals(PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_ENCODER, "hardware"));
    }

    static int resolutionPercent(Context context) {
        String value = PreferenceManager.getDefaultSharedPreferences(context).getString(PREF_RESOLUTION, "100");
        return Integer.parseInt(value);
    }

    static boolean useMicrophone(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_MICROPHONE, false);
    }

    static boolean useGameSound(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_GAME_SOUND, false);
    }

    static boolean autoSave(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREF_AUTO_SAVE, false);
    }

    public static File directory(Context context) {
        File directory = context.getExternalFilesDir("recordings");
        if (directory == null) directory = new File(context.getFilesDir(), "recordings");
        directory.mkdirs();
        return directory;
    }

    /** @return the recordings, newest first */
    public static File[] list(Context context) {
        File[] files = directory(context).listFiles((dir, name) -> name.endsWith(".mp4"));
        if (files == null) return new File[0];
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return files;
    }

    /** Puts a copy into Movies/Copper, where gallery apps can see it. Blocks, keep off the UI thread. */
    public static boolean copyToGallery(Context context, File file) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = context.getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.DISPLAY_NAME, file.getName());
                values.put(MediaStore.Video.Media.MIME_TYPE, MIME);
                values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Copper");
                values.put(MediaStore.Video.Media.IS_PENDING, 1);
                Uri target = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
                if (target == null) return false;
                try (OutputStream output = resolver.openOutputStream(target)) {
                    FileUtils.copyFile(file, output);
                }
                values.clear();
                values.put(MediaStore.Video.Media.IS_PENDING, 0);
                resolver.update(target, values, null, null);
            } else {
                File movies = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES);
                File copy = new File(new File(movies, "Copper"), file.getName());
                FileUtils.copyFile(file, copy);
                MediaScannerConnection.scanFile(context, new String[]{copy.getAbsolutePath()},
                        new String[]{MIME}, null);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            Log.e("RecordingFiles", "Could not copy " + file.getName() + " to the gallery", e);
            return false;
        }
    }

    /** @param action Intent.ACTION_VIEW or Intent.ACTION_SEND */
    public static Intent openIntent(Context context, File file, String action) {
        Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", file);
        Intent intent = new Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (Intent.ACTION_SEND.equals(action)) {
            intent.setType(MIME).putExtra(Intent.EXTRA_STREAM, uri);
        } else {
            intent.setDataAndType(uri, MIME);
        }
        return Intent.createChooser(intent, file.getName());
    }
}
