package git.artdeell.mojo.prefs.screens;

import android.os.Build;
import android.os.Bundle;

import git.artdeell.mojo.Architecture;
import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;

/** Facts about this build of the launcher and the device it runs on, plus the project links */
public class LauncherPreferenceAboutFragment extends LauncherPreferenceFragment {

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        addPreferencesFromResource(R.xml.pref_about);
        show("about_version", BuildConfig.VERSION_NAME);
        show("about_build", BuildConfig.BUILD_TYPE);
        show("about_code", String.valueOf(BuildConfig.VERSION_CODE));
        String packageName = requireContext().getPackageName();
        show("about_package", packageName.contains("debug")
                ? packageName + "\n" + getString(R.string.about_debug_warning) : packageName);
        show("about_arch", Architecture.archAsString(Architecture.getDeviceArchitecture()));
        show("about_model", Build.MANUFACTURER + " " + Build.MODEL);
        show("about_android", getString(R.string.about_android_value, Build.VERSION.RELEASE, Build.VERSION.SDK_INT));

        link("about_readme", "https://github.com/CopperLauncher/Copper-Android#readme");
        link("about_website", "https://copper.maxjubayeryt.com");
        link("about_discord", getString(R.string.social_media_invite));
    }

    private void show(String key, String value) {
        requirePreference(key).setSummary(value);
    }

    private void link(String key, String url) {
        requirePreference(key).setOnPreferenceClickListener(preference -> {
            Tools.openURL(requireActivity(), url);
            return true;
        });
    }
}
