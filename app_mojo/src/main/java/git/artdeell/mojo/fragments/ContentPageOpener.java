package git.artdeell.mojo.fragments;

import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;

import java.io.File;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.R;
import git.artdeell.mojo.modding.modpacks.ContentSession;
import git.artdeell.mojo.modding.modpacks.api.LocalContentResolver;
import git.artdeell.mojo.modding.modpacks.models.ContentType;
import git.artdeell.mojo.modding.modpacks.models.ModItem;
import git.artdeell.mojo.prefs.LauncherPreferences;

/**
 * Opens the page of an installed file in the launcher's content detail screen (or in the content
 * dialog while playing), on its description. The page is found through the file's hash.
 */
public final class ContentPageOpener {
    private ContentPageOpener() {}

    /**
     * Kinds of content that have a page: worlds are folders and screenshots are the player's own,
     * so there is nothing to look up for them.
     */
    public static boolean hasPage(@Nullable ContentType type) {
        return type == ContentType.MOD || type == ContentType.RESOURCE_PACK
                || type == ContentType.SHADER_PACK || type == ContentType.DATAPACK;
    }

    /** Looks the file up in the background, then shows its page. UI thread only. */
    public static void open(@NonNull FragmentActivity activity, @NonNull File file,
                            @Nullable ContentType type, @Nullable String world) {
        if (!hasPage(type) || !file.isFile()) return;
        Toast.makeText(activity, R.string.content_page_finding, Toast.LENGTH_SHORT).show();
        String key = LauncherPreferences.PREF_DISABLE_CURSEFORGE_API
                ? null : LauncherPreferences.resolveCurseforgeApiKey(activity);
        MojoApplication.sExecutorService.execute(() -> {
            ModItem item = LocalContentResolver.resolve(file, key);
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (item == null) {
                    Toast.makeText(activity, R.string.content_page_not_found, Toast.LENGTH_SHORT).show();
                    return;
                }
                Bundle args = new Bundle();
                MainMenuFragment.populateModStoreArgs(activity, args, type);
                args.putString(ModsSearchFragment.ARG_CONTENT_TYPE, type.name());
                if (world != null) args.putString(ModsSearchFragment.ARG_TARGET_WORLD, world);
                ContentDetailFragment.open(activity, item, ModsSearchFragment.createPageApi(activity, args),
                        type, ContentSession.TAB_DESCRIPTION);
            });
        });
    }
}
