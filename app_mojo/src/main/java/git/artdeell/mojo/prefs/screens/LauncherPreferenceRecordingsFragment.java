package git.artdeell.mojo.prefs.screens;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.widget.Toast;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.prefs.BackButtonPreference;
import git.artdeell.mojo.recorder.RecordingFiles;

import java.io.File;

/** The list of saved recordings */
public class LauncherPreferenceRecordingsFragment extends LauncherPreferenceFragment {

    @Override
    public void onCreatePreferences(Bundle b, String str) {
        setPreferenceScreen(getPreferenceManager().createPreferenceScreen(requireContext()));
        fillList();
    }

    private void fillList() {
        // Rows need the preference theme, not the plain activity one
        Context context = getPreferenceManager().getContext();
        PreferenceScreen screen = getPreferenceScreen();
        screen.removeAll();
        screen.addPreference(new BackButtonPreference(context));
        File[] files = RecordingFiles.list(context);
        if (files.length == 0) {
            Preference empty = new Preference(context);
            empty.setTitle(R.string.recorder_no_recordings);
            empty.setIcon(R.drawable.ic_pref_video_library);
            empty.setSelectable(false);
            screen.addPreference(empty);
        }
        for (File file : files) {
            Preference row = new Preference(context);
            row.setTitle(file.getName());
            row.setSummary(Formatter.formatShortFileSize(context, file.length()) + " · "
                    + DateUtils.getRelativeTimeSpanString(file.lastModified()));
            row.setIcon(R.drawable.ic_pref_videocam);
            row.setOnPreferenceClickListener(preference -> {
                showActions(file);
                return true;
            });
            screen.addPreference(row);
        }
    }

    private void showActions(File file) {
        CharSequence[] actions = {getString(R.string.recorder_play), getString(R.string.recorder_share),
                getString(R.string.recorder_save_gallery), getString(R.string.global_delete)};
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(file.getName())
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) open(file, Intent.ACTION_VIEW);
                    else if (which == 1) open(file, Intent.ACTION_SEND);
                    else if (which == 2) saveToGallery(file);
                    else confirmDelete(file);
                })
                .show();
    }

    private void open(File file, String action) {
        try {
            startActivity(RecordingFiles.openIntent(requireContext(), file, action));
        } catch (ActivityNotFoundException e) {
            Tools.showError(requireContext(), e);
        }
    }

    private void saveToGallery(File file) {
        Context context = requireContext().getApplicationContext();
        MojoApplication.sExecutorService.execute(() -> {
            int message = RecordingFiles.copyToGallery(context, file)
                    ? R.string.recorder_saved_gallery : R.string.recorder_save_failed;
            Tools.runOnUiThread(() -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show());
        });
    }

    private void confirmDelete(File file) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.global_delete)
                .setMessage(file.getName())
                .setPositiveButton(R.string.global_delete, (dialog, which) -> {
                    file.delete();
                    fillList();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
