package git.artdeell.mojo.game.platform.cursor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.EnumMap;

import git.artdeell.mojo.Tools;
import git.artdeell.mojo.prefs.LauncherPreferences;

/** Loads the image and hotspot of a standard cursor, user replacements included */
public final class CursorUtils {
    private static final EnumMap<CursorShape, PlatformCursor> CACHE = new EnumMap<>(CursorShape.class);

    private CursorUtils() {}

    public static synchronized @NonNull PlatformCursor load(@NonNull Context context, @NonNull CursorShape shape) {
        PlatformCursor cursor = CACHE.get(shape);
        if(cursor != null) return cursor;
        Bitmap bitmap = loadCustom(shape);
        if(bitmap == null) bitmap = loadDefault(context, shape);
        bitmap = limit(bitmap);
        int hotX = shape.hotX, hotY = shape.hotY;
        if(LauncherPreferences.DEFAULT_PREF != null) {
            hotX = LauncherPreferences.DEFAULT_PREF.getInt(shape.hotXPref(), hotX);
            hotY = LauncherPreferences.DEFAULT_PREF.getInt(shape.hotYPref(), hotY);
        }
        cursor = new PlatformCursor(bitmap, bitmap.getWidth() * hotX / 100, bitmap.getHeight() * hotY / 100);
        CACHE.put(shape, cursor);
        return cursor;
    }

    public static synchronized void invalidate() {
        CACHE.clear();
    }

    private static @Nullable Bitmap loadCustom(CursorShape shape) {
        if(LauncherPreferences.DEFAULT_PREF == null) return null;
        String path = LauncherPreferences.DEFAULT_PREF.getString(shape.pathPref(), null);
        return path == null ? null : BitmapFactory.decodeFile(path);
    }

    private static @NonNull Bitmap loadDefault(Context context, CursorShape shape) {
        Drawable drawable = ContextCompat.getDrawable(context, shape.pointer);
        assert drawable != null;
        int width = (int) Math.max(Tools.dpToPx(64), 128);
        int height = width * drawable.getIntrinsicHeight() / drawable.getIntrinsicWidth();
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static @NonNull Bitmap limit(@NonNull Bitmap bitmap) {
        int max = (int) Math.max(Tools.dpToPx(64), 256);
        if(bitmap.getWidth() <= max && bitmap.getHeight() <= max) return bitmap;
        float scale = (float) max / Math.max(bitmap.getWidth(), bitmap.getHeight());
        return Bitmap.createScaledBitmap(bitmap, Math.max(1, (int) (bitmap.getWidth() * scale)),
                Math.max(1, (int) (bitmap.getHeight() * scale)), true);
    }
}
