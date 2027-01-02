package git.artdeell.mojo.recorder;

import android.app.Activity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.utils.ModChecker;

/** Asks the user to install the FFmpeg plugin */
public final class FfmpegPluginDialog {
    private FfmpegPluginDialog() {}

    public static void show(Activity activity) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.replaymod_ffmpeg_title)
                .setMessage(R.string.recorder_ffmpeg_message)
                .setPositiveButton(R.string.replaymod_ffmpeg_download,
                        (dialog, which) -> Tools.openURL(activity, ModChecker.FFMPEG_DOWNLOAD_URL))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
