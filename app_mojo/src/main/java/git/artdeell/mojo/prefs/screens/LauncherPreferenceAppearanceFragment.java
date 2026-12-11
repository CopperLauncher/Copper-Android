package git.artdeell.mojo.prefs.screens;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.home.HomeTileStyle;
import git.artdeell.mojo.utils.LauncherBackground;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;

import com.google.android.material.color.DynamicColors;

import git.artdeell.mojo.utils.AnimationManager;
import git.artdeell.mojo.utils.ThemeManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import git.artdeell.mojo.R;

/**
 * Theme, color, orientation and animation settings of the launcher.
 */
public class LauncherPreferenceAppearanceFragment extends LauncherPreferenceFragment {

    private final ActivityResultLauncher<String[]> mBackgroundPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) applyBackground(uri);
            });

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        addPreferencesFromResource(R.xml.pref_appearance);
        setupCustomColorVisibility();
        setupBackground();
        setupWallpaperModes();
        setupAnimationPreference();
    }

    /**
     * Everything about the wallpaper only means something while there is one, so it is only shown
     * then. The options for the other screens also need it to be fullscreen, and the cover needs the
     * other screens to show it. Runs when the screen opens and whenever one of those changes.
     * @param fullscreen the new value of the fullscreen option while it is being changed, otherwise null
     * @param otherScreens the same for the option of the other screens
     */
    private void updateWallpaperPreferences(@Nullable Boolean fullscreen, @Nullable Boolean otherScreens) {
        boolean has = LauncherBackground.exists();
        boolean full = fullscreen != null ? fullscreen : LauncherBackground.isFullscreen(requireContext());
        boolean others = otherScreens != null ? otherScreens : LauncherBackground.showOnOtherScreens(requireContext());
        setVisible("remove_custom_launcher_bg", has);
        setVisible(LauncherBackground.PREF_FULLSCREEN, has);
        setVisible(LauncherBackground.PREF_BLUR, has);
        setVisible(LauncherBackground.PREF_OTHER_SCREENS, has && full);
        setVisible(LauncherBackground.PREF_OVERLAY, has && full && others);
        setVisible(HomeTileStyle.PREF_BLUR, has);
    }

    private void setVisible(String key, boolean visible) {
        Preference preference = findPreference(key);
        if (preference != null) preference.setVisible(visible);
    }

    private void setupWallpaperModes() {
        requirePreference(LauncherBackground.PREF_FULLSCREEN).setOnPreferenceChangeListener((preference, value) -> {
            updateWallpaperPreferences(Boolean.TRUE.equals(value), null);
            return true;
        });
        requirePreference(LauncherBackground.PREF_OTHER_SCREENS).setOnPreferenceChangeListener((preference, value) -> {
            updateWallpaperPreferences(null, Boolean.TRUE.equals(value));
            return true;
        });
        updateWallpaperPreferences(null, null);
    }

    private void setupBackground() {
        Preference setPreference = requirePreference("set_custom_launcher_bg");
        Preference removePreference = requirePreference("remove_custom_launcher_bg");

        setPreference.setOnPreferenceClickListener(preference -> {
            // GIFs are images, videos need to be MP4 or anything else Android can play
            mBackgroundPicker.launch(new String[]{"image/*", "video/*"});
            return true;
        });
        removePreference.setOnPreferenceClickListener(preference -> {
            LauncherBackground.remove(requireContext());
            updateWallpaperPreferences(null, null);
            Toast.makeText(requireContext(), R.string.preference_custom_bg_removed, Toast.LENGTH_SHORT).show();
            return true;
        });
    }

    /** The copy of a big video takes a while, it runs in the background */
    private void applyBackground(@NonNull Uri uri) {
        Context appContext = requireContext().getApplicationContext();
        Toast.makeText(appContext, R.string.preference_custom_bg_applying, Toast.LENGTH_SHORT).show();
        MojoApplication.sExecutorService.execute(() -> {
            boolean success = LauncherBackground.setFromUri(appContext, uri);
            Activity activity = getActivity();
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                Toast.makeText(appContext, success ? R.string.preference_custom_bg_set_success
                        : R.string.preference_custom_bg_error, Toast.LENGTH_SHORT).show();
                updateWallpaperPreferences(null, null);
            });
        });
    }

    /** The custom color is only relevant, and only shown, when the custom color source is selected */
    private void setupCustomColorVisibility() {
        ListPreference sourcePreference = requirePreference(ThemeManager.PREF_COLOR_SOURCE, ListPreference.class);
        Preference customColorPreference = requirePreference(ThemeManager.PREF_CUSTOM_COLOR);
        if (!DynamicColors.isDynamicColorAvailable()) removeWallpaperColors(sourcePreference);
        customColorPreference.setVisible(ThemeManager.SOURCE_CUSTOM.equals(sourcePreference.getValue()));
        sourcePreference.setOnPreferenceChangeListener((preference, newValue) -> {
            customColorPreference.setVisible(ThemeManager.SOURCE_CUSTOM.equals(newValue));
            return true;
        });
    }

    /** Wallpaper colors need Android 12, without them the choice would silently do nothing */
    private void removeWallpaperColors(ListPreference preference) {
        CharSequence[] names = preference.getEntries();
        CharSequence[] values = preference.getEntryValues();
        List<CharSequence> keptNames = new ArrayList<>();
        List<CharSequence> keptValues = new ArrayList<>();
        for (int i = 0; i < values.length; i++) {
            if (ThemeManager.SOURCE_DYNAMIC.contentEquals(values[i])) continue;
            keptNames.add(names[i]);
            keptValues.add(values[i]);
        }
        preference.setEntries(keptNames.toArray(new CharSequence[0]));
        preference.setEntryValues(keptValues.toArray(new CharSequence[0]));
        // "dynamic" is the default and looked like the Copper palette here
        String value = preference.getValue();
        if (value == null || ThemeManager.SOURCE_DYNAMIC.equals(value)) {
            preference.setValue(ThemeManager.SOURCE_DEFAULT);
        }
    }

    private void setupAnimationPreference() {
        MultiSelectListPreference animationPreference =
                requirePreference(AnimationManager.PREF_TYPES, MultiSelectListPreference.class);

        // "None" excludes every other type: picking it clears the rest, picking anything else clears it
        animationPreference.setOnPreferenceChangeListener((preference, newValue) -> {
            @SuppressWarnings("unchecked")
            Set<String> selected = new HashSet<>((Set<String>) newValue);
            if (selected.contains(AnimationManager.TYPE_NONE) && selected.size() > 1) {
                Set<String> previous = ((MultiSelectListPreference) preference).getValues();
                if (previous.contains(AnimationManager.TYPE_NONE)) {
                    selected.remove(AnimationManager.TYPE_NONE);
                } else {
                    selected.clear();
                    selected.add(AnimationManager.TYPE_NONE);
                }
                ((MultiSelectListPreference) preference).setValues(selected);
                return false;
            }
            return true;
        });

        animationPreference.setSummaryProvider((Preference.SummaryProvider<MultiSelectListPreference>) preference -> {
            Set<String> values = preference.getValues();
            CharSequence[] entries = preference.getEntries();
            CharSequence[] entryValues = preference.getEntryValues();
            if (values.isEmpty() || values.contains(AnimationManager.TYPE_NONE)) return entries[0];
            StringBuilder summary = new StringBuilder();
            for (int i = 0; i < entryValues.length; i++) {
                if (!values.contains(entryValues[i].toString())) continue;
                if (summary.length() > 0) summary.append(", ");
                summary.append(entries[i]);
            }
            return summary.toString();
        });
    }
}
