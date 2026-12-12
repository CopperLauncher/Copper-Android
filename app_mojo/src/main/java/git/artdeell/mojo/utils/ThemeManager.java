package git.artdeell.mojo.utils;

import android.app.Activity;
import android.app.Application;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.utilities.Hct;

import git.artdeell.mojo.R;

/**
 * Applies the user's theme mode (system / light / dark) and color source:
 * <ul>
 *     <li>dynamic: Material You wallpaper colors, Android 12+ only</li>
 *     <li>default: the static Copper palette</li>
 *     <li>custom: a Material 3 palette generated from a user picked color, works on every Android version</li>
 * </ul>
 * The custom palettes are pre-generated theme overlays, one for each 10 degrees of HCT hue.
 * Material's tonal spot scheme only depends on the hue of its source color, so picking the closest
 * overlay gives the same result as generating the scheme at runtime, within a 5 degree hue error.
 */
public final class ThemeManager {
    public static final String PREF_THEME_MODE = "theme_mode";
    public static final String PREF_COLOR_SOURCE = "color_source";
    public static final String PREF_CUSTOM_COLOR = "theme_custom_color";
    /** -2 (deeper accent colors) to 2 (lighter ones), 0 is the plain palette */
    public static final String PREF_CUSTOM_LIGHTNESS = "theme_custom_lightness";
    /** 0 (plain backgrounds) to 4 (darkest) */
    public static final String PREF_CUSTOM_DARKNESS = "theme_custom_darkness";
    public static final int MAX_LIGHTNESS = 2;
    public static final int MAX_DARKNESS = 4;
    public static final String PREF_FORCE_LANDSCAPE = "force_landscape";
    /** The launcher opens in landscape until the user turns this off */
    public static final boolean DEFAULT_FORCE_LANDSCAPE = true;

    public static final String SOURCE_DYNAMIC = "dynamic";
    public static final String SOURCE_DEFAULT = "default";
    public static final String SOURCE_CUSTOM = "custom";
    /** The sources that start with this are one of the ready made looks of {@link #PRESETS} */
    public static final String SOURCE_PRESET_PREFIX = "preset_";

    /** Ready made looks for the color source list: id, color, lightness, darkness */
    private static final Object[][] PRESETS = {
            {"crimson", 0xFFC62828, -1, 0},
            {"sunset", 0xFFEF6C00, 1, 0},
            {"gold", 0xFFC9A227, 1, 1},
            {"forest", 0xFF2E7D32, -1, 1},
            {"mint", 0xFF26A69A, 2, 0},
            {"ocean", 0xFF1976D2, 0, 0},
            {"midnight", 0xFF3949AB, 0, 3},
            {"lavender", 0xFF7E57C2, 2, 0},
            {"rose", 0xFFD81B60, 1, 0},
            {"amoled", 0xFFB87333, 0, 4},
    };

    public static final int DEFAULT_CUSTOM_COLOR = 0xFFB87333;

    private static final int HUE_STEP = 10;

    private ThemeManager() {}

    /** Call once from Application#onCreate */
    public static void init(Application application) {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(application);
        applyThemeMode(preferences.getString(PREF_THEME_MODE, "system"));
        application.registerActivityLifecycleCallbacks(new ColorCallbacks());
    }

    /** Sets the night mode. AppCompat recreates the visible activities when the mode changes. */
    public static void applyThemeMode(String mode) {
        int nightMode;
        if ("light".equals(mode)) nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        else if ("dark".equals(mode)) nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        else nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        AppCompatDelegate.setDefaultNightMode(nightMode);
    }

    /** @return the HCT hue (0-360) of the color, this is what the generated palette is based on */
    public static double getHue(int color) {
        return Hct.fromInt(color).getHue();
    }

    /** Applies the color source selected in the preferences onto the activity theme */
    public static void applyColors(@NonNull Activity activity) {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        String source = preferences.getString(PREF_COLOR_SOURCE, SOURCE_DYNAMIC);
        if (SOURCE_DYNAMIC.equals(source)) {
            if (DynamicColors.isDynamicColorAvailable()) {
                DynamicColors.applyToActivityIfAvailable(activity);
            }
        } else if (SOURCE_CUSTOM.equals(source)) {
            int color = preferences.getInt(PREF_CUSTOM_COLOR, DEFAULT_CUSTOM_COLOR);
            int overlay = getOverlayForColor(activity, color);
            if (overlay != 0) activity.getTheme().applyStyle(overlay, true);
            applyTones(activity, color,
                    preferences.getInt(PREF_CUSTOM_LIGHTNESS, 0),
                    preferences.getInt(PREF_CUSTOM_DARKNESS, 0));
        } else if (source.startsWith(SOURCE_PRESET_PREFIX)) {
            for (Object[] preset : PRESETS) {
                if (!source.equals(SOURCE_PRESET_PREFIX + preset[0])) continue;
                int color = (int) preset[1];
                int overlay = getOverlayForColor(activity, color);
                if (overlay != 0) activity.getTheme().applyStyle(overlay, true);
                applyTones(activity, color, (int) preset[2], (int) preset[3]);
                break;
            }
        }
    }

    /** Locks the activity to landscape when the user asked for it, otherwise leaves it alone */
    public static void applyForcedOrientation(@NonNull Activity activity) {
        boolean force = PreferenceManager.getDefaultSharedPreferences(activity)
                .getBoolean(PREF_FORCE_LANDSCAPE, DEFAULT_FORCE_LANDSCAPE);
        if (force) activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    /** Puts the lightness and darkness variants on top of the hue palette */
    private static void applyTones(Activity activity, int color, int lightness, int darkness) {
        int accent = 0;
        if (lightness <= -2) accent = R.array.theme_accent_deeper;
        else if (lightness == -1) accent = R.array.theme_accent_deep;
        else if (lightness == 1) accent = R.array.theme_accent_light;
        else if (lightness >= 2) accent = R.array.theme_accent_lighter;

        int[] darkArrays = {R.array.theme_dark_1, R.array.theme_dark_2,
                R.array.theme_dark_3, R.array.theme_dark_4};
        int dark = darkness > 0 ? darkArrays[Math.min(darkness, MAX_DARKNESS) - 1] : 0;

        for (int array : new int[]{accent, dark}) {
            if (array == 0) continue;
            int overlay = getOverlay(activity, array, color);
            if (overlay != 0) activity.getTheme().applyStyle(overlay, true);
        }
    }

    /** The tone an accent color of the palette gets at a lightness, used by the preview */
    public static int accentTone(int tone, int lightness, boolean night) {
        if (lightness <= -2) return tone - (night ? 20 : 18);
        if (lightness == -1) return tone - (night ? 10 : 9);
        if (lightness == 1) return tone + 6;
        if (lightness >= 2) return tone + (night ? 11 : 12);
        return tone;
    }

    /** The tone of the background at a darkness, used by the preview */
    public static double backgroundTone(int darkness, boolean night) {
        if (night) return darkness >= MAX_DARKNESS ? 0 : 6 * (1 - 0.2 * darkness);
        return 98 - 4.5 * darkness;
    }

    private static int getOverlayForColor(Activity activity, int color) {
        return getOverlay(activity, R.array.theme_hue_overlays, color);
    }

    private static int getOverlay(Activity activity, int array, int color) {
        int count = 360 / HUE_STEP;
        int index = (int) Math.round(getHue(color) / HUE_STEP) % count;
        TypedArray overlays = activity.getResources().obtainTypedArray(array);
        try {
            return overlays.getResourceId(index, 0);
        } finally {
            overlays.recycle();
        }
    }

    private static class ColorCallbacks implements Application.ActivityLifecycleCallbacks {
        @Override
        public void onActivityPreCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            applyColors(activity);
            AnimationManager.applyToActivity(activity);
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            // Before Android 10 there is no pre-created callback, but this still runs before setContentView.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                applyColors(activity);
                AnimationManager.applyToActivity(activity);
            }
        }

        @Override public void onActivityStarted(@NonNull Activity activity) {}
        @Override public void onActivityResumed(@NonNull Activity activity) {}
        @Override public void onActivityPaused(@NonNull Activity activity) {}
        @Override public void onActivityStopped(@NonNull Activity activity) {}
        @Override public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {}
        @Override public void onActivityDestroyed(@NonNull Activity activity) {}
    }
}
