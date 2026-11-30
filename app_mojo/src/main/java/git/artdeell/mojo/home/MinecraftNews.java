package git.artdeell.mojo.home;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.text.HtmlCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import git.artdeell.mojo.MojoApplication;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.utils.DownloadUtils;

/**
 * The latest articles of minecraft.net, for the news section of the portrait home screen and the
 * news tile of the landscape one. Fetched from the search API the website itself uses, newest
 * first, and cached for a day.
 */
public final class MinecraftNews {
    private static final String TAG = "MinecraftNews";
    private static final String API_URL = "https://net-secondary.web.minecraft-services.net/api/v1.0/en-us/search?sortType=Recent&category=News&newsOnly=true&pageSize=5";
    /** The articles page of minecraft.net, opened when there is no news to show */
    public static final String ARTICLES_URL = "https://www.minecraft.net/en-us/articles";
    private static final String CACHE_NAME = "mc_news.json";
    private static final int MAX_ARTICLES = 5;
    /** Tag of the real news, the search also returns marketplace articles */
    private static final String NEWS_TAG = "minecraft:news";

    private MinecraftNews() {}

    public static final class Article {
        public final String title;
        public final String description;
        public final String url;
        @Nullable public final String image;
        /** Publish time in seconds since epoch, 0 when the article doesn't say */
        public final long time;

        Article(String title, String description, String url, @Nullable String image, long time) {
            this.title = title;
            this.description = description;
            this.url = url;
            this.image = image;
            this.time = time;
        }

        @NonNull
        public String formatDate() {
            if (time <= 0) return "";
            return new SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(new Date(time * 1000L));
        }
    }

    public interface Listener {
        /** @param articles the news, empty when they couldn't be loaded */
        void onNews(@NonNull List<Article> articles);
    }

    /** Loads the news, the listener always runs on the main thread */
    public static void load(@NonNull Context context, @NonNull Listener listener) {
        MojoApplication.sExecutorService.execute(() -> {
            List<Article> articles = new ArrayList<>();
            try {
                articles = DownloadUtils.downloadStringCached(API_URL, CACHE_NAME, MinecraftNews::parse);
            } catch (Exception e) {
                Log.i(TAG, "Failed to load the news", e);
            }
            final List<Article> result = articles;
            Tools.runOnUiThread(() -> listener.onNews(result));
        });
    }

    private static List<Article> parse(String json) throws DownloadUtils.ParseException {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            JsonArray results = root.getAsJsonObject("result").getAsJsonArray("results");
            List<Article> news = new ArrayList<>();
            List<Article> others = new ArrayList<>();
            for (JsonElement element : results) {
                JsonObject object = element.getAsJsonObject();
                String title = text(object, "title");
                String url = text(object, "url");
                if (title == null || url == null) continue;
                long time = object.has("time") && object.get("time").isJsonPrimitive()
                        ? object.get("time").getAsLong() : 0;
                Article article = new Article(decode(title), decode(text(object, "description")),
                        url, text(object, "image"), time);
                if (hasTag(object.get("tags"), NEWS_TAG)) news.add(article);
                else others.add(article);
            }
            List<Article> chosen = !news.isEmpty() ? news : others;
            return new ArrayList<>(chosen.subList(0, Math.min(MAX_ARTICLES, chosen.size())));
        } catch (Exception e) {
            throw new DownloadUtils.ParseException(e);
        }
    }

    @Nullable
    private static String text(@NonNull JsonObject object, @NonNull String key) {
        JsonElement element = object.get(key);
        return element == null || !element.isJsonPrimitive() ? null : element.getAsString();
    }

    private static boolean hasTag(@Nullable JsonElement tags, @NonNull String wanted) {
        if (tags == null || !tags.isJsonArray()) return false;
        for (JsonElement tag : tags.getAsJsonArray()) {
            if (tag.isJsonPrimitive() && wanted.equals(tag.getAsString())) return true;
        }
        return false;
    }

    /** The API returns HTML entities in the titles and descriptions */
    @Nullable
    private static String decode(@Nullable String text) {
        if (text == null) return null;
        return HtmlCompat.fromHtml(text, HtmlCompat.FROM_HTML_MODE_LEGACY).toString();
    }
}
