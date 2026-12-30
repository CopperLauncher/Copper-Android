package git.artdeell.mojo.prefs.screens;

import android.os.Bundle;

import androidx.preference.SwitchPreferenceCompat;

import git.artdeell.mojo.utils.GithubUpdater;
import git.artdeell.mojo.utils.GpuUtils;

import git.artdeell.mojo.R;

public class LauncherPreferenceExperimentalFragment extends LauncherPreferenceFragment {

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        addPreferencesFromResource(R.xml.pref_experimental);
        SwitchPreferenceCompat sysmem = requirePreference("freedrenoSysmem", SwitchPreferenceCompat.class);
        SwitchPreferenceCompat ubwc = requirePreference("ubwcWorkaround", SwitchPreferenceCompat.class);
        boolean hasFreedreno = GpuUtils.getGlInfo().isAdreno();
        sysmem.setVisible(hasFreedreno);
        ubwc.setVisible(hasFreedreno);

        SwitchPreferenceCompat githubUpdates = requirePreference("githubUpdates", SwitchPreferenceCompat.class);
        githubUpdates.setOnPreferenceChangeListener((preference, newValue) -> {
            if (Boolean.TRUE.equals(newValue) && getActivity() != null) {
                git.artdeell.mojo.prefs.LauncherPreferences.PREF_GITHUB_UPDATES = true;
                GithubUpdater.requestInstallPermission(getActivity());
                GithubUpdater.check(getActivity(), true);
            }
            return true;
        });
    }
}
