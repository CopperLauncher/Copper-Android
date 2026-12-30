package git.artdeell.mojo.utils;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

import git.artdeell.mojo.BuildConfig;
import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.prefs.LauncherPreferences;

/** Looks for a newer release on GitHub, downloads its APK and hands it to the installer. */
public final class GithubUpdater {
    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/CopperLauncher/Copper-Android/releases/latest";
    private static final String KEY_LAST_CHECK = "githubUpdateLastCheck";
    private static final String KEY_REMIND_AFTER = "githubUpdateRemindAfter";
    private static final long CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L;
    private static final long REMIND_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000L;
    private static final AtomicBoolean CHECK_RUNNING = new AtomicBoolean(false);

    private GithubUpdater() {}

    public static void check(Activity activity) {
        check(activity, false);
    }

    public static void check(Activity activity, boolean force) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (!LauncherPreferences.PREF_GITHUB_UPDATES) return;
        // Google Play builds update through the store, other builds are not the shipped app
        if ("gplay".equals(BuildConfig.BUILD_TYPE) || BuildConfig.DEBUG) return;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        long lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L);
        if (!force && System.currentTimeMillis() - lastCheck < CHECK_INTERVAL_MS) return;
        if (!force && System.currentTimeMillis() < prefs.getLong(KEY_REMIND_AFTER, 0L)) return;
        if (!CHECK_RUNNING.compareAndSet(false, true)) return;

        Activity target = activity;
        MojoApplication.sExecutorService.execute(() -> {
            try {
                prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();
                JsonObject release = fetchLatestRelease();
                if (release == null) return;
                String tag = release.has("tag_name") ? release.get("tag_name").getAsString() : "";
                String latest = stripPrefix(tag);
                if (!isNewer(latest, currentVersion())) return;
                String apkUrl = findApkUrl(release);
                if (apkUrl == null) return;
                String notes = release.has("body") && !release.get("body").isJsonNull()
                        ? release.get("body").getAsString().trim() : "";
                target.runOnUiThread(() -> showUpdateDialog(target, latest, apkUrl, notes));
            } finally {
                CHECK_RUNNING.set(false);
            }
        });
    }

    private static JsonObject fetchLatestRelease() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "Copper");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            try (InputStream in = connection.getInputStream()) {
                String body = Tools.read(in);
                JsonElement parsed = JsonParser.parseString(body);
                return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String findApkUrl(JsonObject release) {
        if (!release.has("assets") || !release.get("assets").isJsonArray()) return null;
        JsonArray assets = release.getAsJsonArray("assets");
        String fallback = null;
        for (JsonElement element : assets) {
            if (!element.isJsonObject()) continue;
            JsonObject asset = element.getAsJsonObject();
            String name = asset.has("name") ? asset.get("name").getAsString() : "";
            String url = asset.has("browser_download_url") ? asset.get("browser_download_url").getAsString() : null;
            if (url == null || !name.toLowerCase().endsWith(".apk")) continue;
            if (name.toLowerCase().contains("release")) return url;
            if (fallback == null) fallback = url;
        }
        return fallback;
    }

    private static void showUpdateDialog(Activity activity, String latestVersion, String apkUrl, String releaseNotes) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        String message = activity.getString(R.string.github_update_message, latestVersion, currentDisplayVersion());
        if (releaseNotes != null && !releaseNotes.isEmpty()) message += "\n\n" + releaseNotes;
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.github_update_title)
                .setMessage(message)
                .setPositiveButton(R.string.global_download, (dialog, which) -> downloadAndInstall(activity, apkUrl))
                .setNeutralButton(R.string.github_update_remind_later, (dialog, which) ->
                        prefs.edit().putLong(KEY_REMIND_AFTER, System.currentTimeMillis() + REMIND_INTERVAL_MS).apply())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public static void requestInstallPermission(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        if (activity.getPackageManager().canRequestPackageInstalls()) return;
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName()));
        activity.startActivity(intent);
    }

    private static void downloadAndInstall(Activity activity, String apkUrl) {
        ProgressBar progressBar = new ProgressBar(activity);
        progressBar.setIndeterminate(true);
        int padding = (int) (24 * activity.getResources().getDisplayMetrics().density);
        progressBar.setPadding(padding, padding, padding, padding);
        AlertDialog progressDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.github_update_downloading)
                .setView(progressBar)
                .setCancelable(false)
                .show();

        MojoApplication.sExecutorService.execute(() -> {
            File apkFile = null;
            Exception failure = null;
            try {
                apkFile = downloadApk(activity, apkUrl, progressBar);
            } catch (Exception e) {
                failure = e;
            }
            File result = apkFile;
            Exception error = failure;
            activity.runOnUiThread(() -> {
                progressDialog.dismiss();
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (error != null || result == null) {
                    Toast.makeText(activity, R.string.github_update_failed, Toast.LENGTH_LONG).show();
                } else {
                    installApk(activity, result);
                }
            });
        });
    }

    private static File downloadApk(Activity activity, String apkUrl, ProgressBar progressBar) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(apkUrl).openConnection();
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(60000);
        connection.setRequestProperty("User-Agent", "Copper");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException("HTTP " + connection.getResponseCode());
            }
            long total = connection.getContentLengthLong();
            if (total > 0) {
                activity.runOnUiThread(() -> {
                    progressBar.setIndeterminate(false);
                    progressBar.setMax(100);
                });
            }
            File tempFile = new File(activity.getCacheDir(), "copper-update-download.apk");
            File apkFile = new File(activity.getCacheDir(), "copper-update.apk");
            try (InputStream in = connection.getInputStream();
                 OutputStream out = new FileOutputStream(tempFile)) {
                byte[] buffer = new byte[8192];
                long downloaded = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    downloaded += read;
                    if (total > 0) {
                        long percent = downloaded * 100 / total;
                        activity.runOnUiThread(() -> progressBar.setProgress((int) percent));
                    }
                }
            }
            if (apkFile.exists()) apkFile.delete();
            if (!tempFile.renameTo(apkFile)) throw new IllegalStateException("Could not save the update");
            return apkFile;
        } finally {
            connection.disconnect();
        }
    }

    private static void installApk(Activity activity, File apkFile) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity, R.string.github_update_install_permission, Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
            return;
        }
        Uri apkUri = FileProvider.getUriForFile(activity,
                activity.getPackageName() + ".fileprovider", apkFile);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startActivity(intent);
    }

    private static String currentDisplayVersion() {
        return BuildConfig.VERSION_NAME;
    }

    private static String currentVersion() {
        return stripPrefix(baseVersion(BuildConfig.VERSION_NAME));
    }

    private static String baseVersion(String versionName) {
        if (versionName == null) return "";
        int suffixStart = versionName.indexOf('-');
        return suffixStart >= 0 ? versionName.substring(0, suffixStart) : versionName;
    }

    private static String stripPrefix(String version) {
        if (version == null) return "";
        String trimmed = version.trim();
        if (trimmed.startsWith("v") || trimmed.startsWith("V")) return trimmed.substring(1);
        return trimmed;
    }

    static boolean isNewer(String latest, String current) {
        int[] latestParts = parseVersion(latest);
        int[] currentParts = parseVersion(current);
        int length = Math.max(latestParts.length, currentParts.length);
        for (int i = 0; i < length; i++) {
            int latestPart = i < latestParts.length ? latestParts[i] : 0;
            int currentPart = i < currentParts.length ? currentParts[i] : 0;
            if (latestPart != currentPart) return latestPart > currentPart;
        }
        return false;
    }

    private static int[] parseVersion(String version) {
        String base = baseVersion(stripPrefix(version));
        if (base.isEmpty()) return new int[0];
        String[] segments = base.split("\\.");
        int[] parts = new int[segments.length];
        for (int i = 0; i < segments.length; i++) {
            StringBuilder digits = new StringBuilder();
            for (int j = 0; j < segments[i].length(); j++) {
                char c = segments[i].charAt(j);
                if (!Character.isDigit(c)) break;
                digits.append(c);
            }
            try {
                parts[i] = digits.length() == 0 ? 0 : Integer.parseInt(digits.toString());
            } catch (NumberFormatException e) {
                parts[i] = 0;
            }
        }
        return parts;
    }
}
