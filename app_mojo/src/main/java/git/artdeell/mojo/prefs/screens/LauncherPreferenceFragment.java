package git.artdeell.mojo.prefs.screens;


import git.artdeell.mojo.prefs.BackButtonPreference;
import git.artdeell.mojo.fragments.SettingsHostFragment;
import androidx.preference.PreferenceScreen;
import android.content.res.Configuration;
import android.content.pm.ActivityInfo;
import git.artdeell.mojo.utils.AnimationManager;
import git.artdeell.mojo.utils.ThemeColors;
import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.recyclerview.widget.RecyclerView;

import git.artdeell.mojo.LauncherActivity;
import git.artdeell.mojo.R;
import git.artdeell.mojo.prefs.LauncherPreferences;
import git.artdeell.mojo.prefs.PreferenceCardDecoration;
import git.artdeell.mojo.recorder.GameRecorder;
import git.artdeell.mojo.utils.ThemeManager;

/**
 * Preference for the main screen, any sub-screen should inherit this class for consistent behavior,
 * overriding only onCreatePreferences
 */
public class LauncherPreferenceFragment extends PreferenceFragmentCompat implements SharedPreferences.OnSharedPreferenceChangeListener {
    protected Runnable mVisibilityUpdater = () -> {};
    private boolean mRecreatePending;

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        // The list of categories in the left pane of the two-pane settings draws on the host background
        if(!isSettingsListPane()) view.setBackgroundColor(ThemeColors.surface(view.getContext()));
        super.onViewCreated(view, savedInstanceState);
        AnimationManager.applyListAnimation(getListView());
        applyCardLook();
    }

    private void applyCardLook() {
        setDivider(null);
        setDividerHeight(0);
        RecyclerView list = getListView();
        list.addItemDecoration(new PreferenceCardDecoration(list));
        // Showing or hiding a row changes which of its neighbours end a card
        list.post(() -> {
            if(list.getAdapter() == null) return;
            list.getAdapter().registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
                @Override
                public void onItemRangeInserted(int start, int count) {
                    list.post(list::invalidateItemDecorations);
                }

                @Override
                public void onItemRangeRemoved(int start, int count) {
                    list.post(list::invalidateItemDecorations);
                }
            });
        });
    }

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        mVisibilityUpdater = this::updateVisibility;
        addPreferencesFromResource(R.xml.pref_main);
        // The right pane of the two-pane settings has its own back button
        if(isSettingsListPane()) removeBackButton();
        setupNotificationRequestPreference();
        // Recording needs Android 7
        requirePreference("recorder_screen_setting").setVisible(GameRecorder.isSupported());
    }

    /** @return whether this is the list of categories inside the left pane of the two-pane settings */
    private boolean isSettingsListPane() {
        // Only the category list itself, not the categories that extend this fragment
        return getClass() == LauncherPreferenceFragment.class
                && getParentFragment() instanceof SettingsHostFragment
                && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private void removeBackButton() {
        PreferenceScreen screen = getPreferenceScreen();
        for(int i = 0; i < screen.getPreferenceCount(); i++) {
            Preference preference = screen.getPreference(i);
            if(preference instanceof BackButtonPreference) {
                screen.removePreference(preference);
                return;
            }
        }
    }

    private void updateVisibility(){
        requirePreference("notification_permission_request").setVisible(!getLauncherActivity().checkForPermission(33, Manifest.permission.POST_NOTIFICATIONS));
    }

    private void setupNotificationRequestPreference() {
        Preference mRequestNotificationPermissionPreference = requirePreference("notification_permission_request");
        Activity activity = getActivity();
        if(activity instanceof LauncherActivity) {
            mRequestNotificationPermissionPreference.setOnPreferenceClickListener(preference -> {
                ((LauncherActivity) activity).askForPermission(33, Manifest.permission.POST_NOTIFICATIONS);
                return true;
            });
        }else{
            mRequestNotificationPermissionPreference.setVisible(false);
        }
        updateVisibility();
    }

    @Override
    public void onResume() {
        super.onResume();
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.registerOnSharedPreferenceChangeListener(this);
        mVisibilityUpdater.run();
    }

    @Override
    public void onPause() {
        SharedPreferences sharedPreferences = getPreferenceManager().getSharedPreferences();
        if(sharedPreferences != null) sharedPreferences.unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences p, String s) {
        LauncherPreferences.loadPreferences(getContext());
        if(ThemeManager.PREF_THEME_MODE.equals(s)) {
            ThemeManager.applyThemeMode(p.getString(s, "system"));
        }else if(ThemeManager.PREF_COLOR_SOURCE.equals(s) || ThemeManager.PREF_CUSTOM_COLOR.equals(s)
                || ThemeManager.PREF_CUSTOM_LIGHTNESS.equals(s) || ThemeManager.PREF_CUSTOM_DARKNESS.equals(s)
                || AnimationManager.PREF_TYPES.equals(s) || AnimationManager.PREF_STYLE.equals(s)) {
            scheduleRecreate();
        }else if(ThemeManager.PREF_FORCE_LANDSCAPE.equals(s)) {
            Activity activity = getActivity();
            if(activity == null) return;
            if(p.getBoolean(s, ThemeManager.DEFAULT_FORCE_LANDSCAPE)) {
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            }else if(activity instanceof LauncherActivity) {
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            }
        }
    }

    /** Recreates the activity to apply a new theme, only once even if multiple keys changed together */
    private void scheduleRecreate() {
        Activity activity = getActivity();
        if(activity == null || mRecreatePending) return;
        mRecreatePending = true;
        activity.getWindow().getDecorView().post(activity::recreate);
    }

    protected Preference requirePreference(CharSequence key) {
        Preference preference = findPreference(key);
        if(preference != null) return preference;
        throw new IllegalStateException("Preference "+key+" is null");
    }
    @SuppressWarnings("unchecked")
    protected <T extends Preference> T requirePreference(CharSequence key, Class<T> preferenceClass) {
        Preference preference = requirePreference(key);
        if(preferenceClass.isInstance(preference)) return (T)preference;
        throw new IllegalStateException("Preference "+key+" is not an instance of "+preferenceClass.getSimpleName());
    }
    protected LauncherActivity getLauncherActivity(){
        return ((LauncherActivity) getActivity());
    }
}
