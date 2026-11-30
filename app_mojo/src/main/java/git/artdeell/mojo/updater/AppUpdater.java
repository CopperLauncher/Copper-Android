package git.artdeell.mojo.updater;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.kdt.mcgui.ProgressLayout;

import java.io.File;
import java.io.IOException;
import java.util.Locale;

import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.utils.DownloadUtils;

/**
 * Checks GitHub for a newer release of the launcher (in the spirit of burgyl/SelfUpdatingApp) and
 * offers to download and install its APK. The check runs at most once every few hours, and the
 * popup is shown once per release: "Later" dismisses it until a newer version comes out.
 */
public final class AppUpdater {
    private static final String TAG = "AppUpdater";
    /** The latest release endpoint skips prereleases, so nightlies don't count as updates */
    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/CopperLauncher/Copper-Android/releases/latest";
    public static final String RELEASES_PAGE = "https://github.com/CopperLauncher/Copper-Android/releases";
    private static final String APK_FILE_NAME = "Copper-update.apk";
    private static final String CONTENT_TYPE_APK = "application/vnd.android.package-archive";
    private static final long CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000;
    private static final String PREF_LAST_CHECK = "app_update_last_check";
    private static final String PREF_DISMISSED_VERSION = "app_update_dismissed_version";

    private AppUpdater() {}

    private static final class Release {
        String tag;
        String name;
        String body;
        String pageUrl;
        String apkUrl;
    }

    /** Starts the check in the background; pops a dialog on the activity when a newer release exists */
    public static void checkForUpdate(@NonNull Activity activity) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        long now = System.currentTimeMillis();
        if (now - prefs.getLong(PREF_LAST_CHECK, 0) < CHECK_INTERVAL_MS) return;
        prefs.edit().putLong(PREF_LAST_CHECK, now).apply();
        MojoApplication.sExecutorService.execute(() -> {
            String local = currentVersion();
            // Builds without git metadata report LOCAL-<date>, there is nothing to compare against
            if (!local.isEmpty() && !Character.isDigit(local.charAt(0))) return;
            Release release = fetchLatestRelease();
            if (release == null || release.apkUrl == null) return;
            if (compareVersions(release.tag, local) <= 0) return;
            if (release.tag.equals(prefs.getString(PREF_DISMISSED_VERSION, null))) return;
            Tools.runOnUiThread(() -> showUpdateDialog(activity, release));
        });
    }

    @Nullable
    private static Release fetchLatestRelease() {
        try {
            String json = DownloadUtils.downloadString(LATEST_RELEASE_URL);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            Release release = new Release();
            release.tag = stripV(text(root, "tag_name"));
            release.name = text(root, "name");
            release.body = text(root, "body");
            release.pageUrl = text(root, "html_url");
            JsonArray assets = root.getAsJsonArray("assets");
            if (assets != null) {
                for (JsonElement element : assets) {
                    JsonObject asset = element.getAsJsonObject();
                    String assetName = text(asset, "name");
                    if (assetName != null && assetName.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                        release.apkUrl = text(asset, "browser_download_url");
                        break;
                    }
                }
            }
            return release.tag == null ? null : release;
        } catch (Exception e) {
            Log.i(TAG, "Failed to check for updates", e);
            return null;
        }
    }

    /** The version of this build without the date/commit/branch suffix, e.g. 1.0.3 */
    @NonNull
    private static String currentVersion() {
        String versionName = BuildConfig.VERSION_NAME;
        int dash = versionName.indexOf('-');
        return dash < 0 ? versionName : versionName.substring(0, dash);
    }

    /** Compares two dotted versions numerically, tags may carry a leading v */
    static int compareVersions(@Nullable String a, @Nullable String b) {
        if (a == null) return -1;
        if (b == null) return 1;
        String[] pa = stripV(a).split("\\."), pb = stripV(b).split("\\.");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int x = i < pa.length ? parsePart(pa[i]) : 0;
            int y = i < pb.length ? parsePart(pb[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    @Nullable
    private static String stripV(@Nullable String version) {
        if (version == null) return null;
        return version.startsWith("v") || version.startsWith("V") ? version.substring(1) : version;
    }

    private static int parsePart(String part) {
        try {
            return Integer.parseInt(part.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Nullable
    private static String text(@NonNull JsonObject object, @NonNull String key) {
        JsonElement element = object.get(key);
        return element == null || !element.isJsonPrimitive() ? null : element.getAsString();
    }

    private static void showUpdateDialog(@NonNull Activity activity, @NonNull Release release) {
        if (activity.isDestroyed() || activity.isFinishing()) return;

        // The changelog of the release, capped at a bit more than half the screen
        TextView changelog = new TextView(activity);
        changelog.setTextSize(13);
        String text = (release.name == null ? release.tag : release.name)
                + (release.body == null || release.body.isEmpty() ? "" : "\n\n" + release.body);
        changelog.setText(text);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(changelog, new ScrollView.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        int maxHeight = activity.getResources().getDisplayMetrics().heightPixels * 3 / 5;
        FrameLayout box = new FrameLayout(activity);
        box.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, maxHeight));

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.update_available_title)
                .setMessage(activity.getString(R.string.update_available_message, release.tag, currentVersion()))
                .setView(box)
                .setPositiveButton(R.string.update_button, (d, w) -> startDownload(activity, release))
                .setNeutralButton(R.string.update_release_page,
                        (d, w) -> Tools.openURL(activity, release.pageUrl != null ? release.pageUrl : RELEASES_PAGE))
                .setNegativeButton(R.string.update_later, (d, w) ->
                        PreferenceManager.getDefaultSharedPreferences(activity)
                                .edit().putString(PREF_DISMISSED_VERSION, release.tag).apply())
                .show();
    }

    private static void startDownload(@NonNull Activity activity, @NonNull Release release) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            // Without this the system refuses the install intent on Android 8 and newer
            Toast.makeText(activity, R.string.update_install_permission, Toast.LENGTH_LONG).show();
            try {
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName())));
            } catch (ActivityNotFoundException e) {
                Tools.openURL(activity, RELEASES_PAGE);
            }
            return;
        }
        File dir = activity.getExternalFilesDir(null);
        if (dir == null) dir = new File(activity.getCacheDir(), "updates");
        if (!dir.isDirectory() && !dir.mkdirs()) dir = activity.getCacheDir();
        final File apk = new File(dir, APK_FILE_NAME);
        if (apk.exists()) apk.delete();
        MojoApplication.sExecutorService.execute(() -> {
            try {
                DownloadUtils.downloadFileTracked(release.apkUrl, apk, (done, total) -> {
                    if (total > 0) {
                        int progress = (int) (done * 100 / total);
                        ProgressLayout.setProgress(ProgressLayout.APP_UPDATE, progress,
                                R.string.update_downloading, progress);
                    }
                });
                ProgressLayout.clearProgress(ProgressLayout.APP_UPDATE);
                // A truncated download would fail the install anyway, don't hand it over
                if (apk.length() < 1024 * 1024) throw new IOException("APK is too small: " + apk.length());
                Tools.runOnUiThread(() -> installApk(activity, apk));
            } catch (Exception e) {
                Log.i(TAG, "Update download failed", e);
                apk.delete();
                ProgressLayout.clearProgress(ProgressLayout.APP_UPDATE);
                Tools.runOnUiThread(() ->
                        Toast.makeText(activity, R.string.update_download_failed, Toast.LENGTH_LONG).show());
            }
        });
    }

    private static void installApk(@NonNull Activity activity, @NonNull File apk) {
        if (activity.isDestroyed() || activity.isFinishing()) return;
        try {
            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".fileprovider", apk);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, CONTENT_TYPE_APK);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(intent);
        } catch (Exception e) {
            Tools.showError(activity, e);
        }
    }
}
