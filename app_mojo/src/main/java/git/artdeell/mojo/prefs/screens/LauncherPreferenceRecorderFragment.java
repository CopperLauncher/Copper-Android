package git.artdeell.mojo.prefs.screens;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.preference.SwitchPreferenceCompat;

import git.artdeell.mojo.R;
import git.artdeell.mojo.recorder.RecordingFiles;

public class LauncherPreferenceRecorderFragment extends LauncherPreferenceFragment {

    private String mPendingSwitch;

    private final ActivityResultLauncher<String> mAudioPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (mPendingSwitch == null) return;
                SwitchPreferenceCompat requested = findPreference(mPendingSwitch);
                if (requested != null) requested.setChecked(granted);
            });

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        addPreferencesFromResource(R.xml.pref_recorder);
        requirePreference(RecordingFiles.PREF_GAME_SOUND)
                .setVisible(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q);
        askForAudioOnEnable(RecordingFiles.PREF_GAME_SOUND);
        askForAudioOnEnable(RecordingFiles.PREF_MICROPHONE);
    }

    private void askForAudioOnEnable(String key) {
        requirePreference(key).setOnPreferenceChangeListener((preference, value) -> {
            if (!Boolean.TRUE.equals(value) || ContextCompat.checkSelfPermission(requireContext(),
                    Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                return true;
            }
            // The switch turns on once the permission is granted
            mPendingSwitch = key;
            mAudioPermission.launch(Manifest.permission.RECORD_AUDIO);
            return false;
        });
    }
}
