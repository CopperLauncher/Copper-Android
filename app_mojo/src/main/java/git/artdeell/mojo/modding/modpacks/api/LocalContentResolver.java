package git.artdeell.mojo.modding.modpacks.api;

import android.util.Log;

import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import git.artdeell.mojo.modding.modpacks.models.Constants;
import git.artdeell.mojo.modding.modpacks.models.ModItem;
import git.artdeell.mojo.modding.optifine.InstalledModAdapter;
import git.artdeell.mojo.utils.GsonJsonUtils;
import git.artdeell.mojo.utils.Murmur2;

/** Finds the page of the project an installed file came from, by its hash (Modrinth first, then CurseForge). */
public final class LocalContentResolver {
    private static final String TAG = "LocalContentResolver";
    private static final String MODRINTH_API = "https://api.modrinth.com/v2";
    private static final String CURSEFORGE_API = "https://api.curseforge.com/v1";

    private LocalContentResolver() {}

    /**
     * Blocking, call it off the main thread.
     * @param curseforgeKey null or empty when CurseForge is not to be asked
     * @return the project the file belongs to, null when no site knows the file
     */
    @Nullable
    public static ModItem resolve(File file, @Nullable String curseforgeKey) {
        ModItem item = fromModrinth(file);
        if (item != null) return item;
        return curseforgeKey == null || curseforgeKey.isEmpty() ? null : fromCurseforge(file, curseforgeKey);
    }

    @Nullable
    private static ModItem fromModrinth(File file) {
        try {
            String sha1 = InstalledModAdapter.sha1Hex(file);
            if (sha1 == null) return null;
            ApiHandler modrinth = new ApiHandler(MODRINTH_API);
            HashMap<String, Object> params = new HashMap<>();
            params.put("algorithm", "sha1");
            JsonObject version = modrinth.get("version_file/" + sha1, params, JsonObject.class);
            if (version == null || !version.has("project_id")) return null;
            String projectId = version.get("project_id").getAsString();
            JsonObject project = modrinth.get("project/" + projectId, JsonObject.class);
            if (project == null) return null;
            ModItem item = new ModItem(Constants.SOURCE_MODRINTH,
                    "modpack".equals(string(project, "project_type")), projectId,
                    string(project, "title"), string(project, "description"), string(project, "icon_url"));
            item.downloads = GsonJsonUtils.getLongSafe(project, "downloads", -1);
            item.favorites = GsonJsonUtils.getLongSafe(project, "followers", -1);
            return item;
        } catch (Exception e) {
            Log.w(TAG, "Modrinth lookup failed for " + file.getName() + ": " + e.getMessage());
            return null;
        }
    }

    @Nullable
    private static ModItem fromCurseforge(File file, String key) {
        try {
            JsonArray fingerprints = new JsonArray();
            fingerprints.add(Murmur2.hashFile(file));
            JsonObject body = new JsonObject();
            body.add("fingerprints", fingerprints);
            Map<String, String> headers = new HashMap<>();
            headers.put("x-api-key", key);
            headers.put("Content-Type", "application/json");
            headers.put("Accept", "application/json");
            String raw = ApiHandler.postRaw(headers, CURSEFORGE_API + "/fingerprints", body.toString());
            if (raw == null) return null;
            JsonObject response = JsonParser.parseString(raw).getAsJsonObject();
            if (!response.has("data")) return null;
            JsonArray matches = response.getAsJsonObject("data").getAsJsonArray("exactMatches");
            if (matches == null || matches.size() == 0) return null;
            JsonObject matched = matches.get(0).getAsJsonObject().getAsJsonObject("file");
            if (matched == null || !matched.has("modId")) return null;
            JsonObject mod = new ApiHandler(CURSEFORGE_API, key)
                    .get("mods/" + matched.get("modId").getAsInt(), JsonObject.class);
            if (mod == null || !mod.has("data")) return null;
            return CurseforgeApi.toModItem(mod.getAsJsonObject("data"), false);
        } catch (Exception e) {
            Log.w(TAG, "CurseForge lookup failed for " + file.getName() + ": " + e.getMessage());
            return null;
        }
    }

    @Nullable
    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() ? null : element.getAsString();
    }
}
