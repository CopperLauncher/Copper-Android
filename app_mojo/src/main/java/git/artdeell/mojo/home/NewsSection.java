package git.artdeell.mojo.home;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.utils.RemoteImageLoader;

/**
 * The Minecraft news on the portrait home screen, below the Wiki and Discord buttons: a header
 * and the latest articles of minecraft.net, each row opens its article. The whole section stays
 * hidden while the news loads and when there is nothing to show.
 */
public final class NewsSection {
    private static final int MAX_ROWS = 3;
    /** The picture of a row, in pixels, loaded at double that for sharpness on dense screens */
    private static final int ROW_IMAGE_PX = 160;

    private NewsSection() {}

    public static void bind(@NonNull View section, @NonNull Activity activity) {
        LinearLayout rows = section.findViewById(R.id.news_rows);
        if (rows == null) return;
        rows.removeAllViews();
        section.setVisibility(View.GONE);
        MinecraftNews.load(section.getContext(), articles -> {
            if (articles.isEmpty() || rows.getContext() == null) return;
            section.setVisibility(View.VISIBLE);
            LayoutInflater inflater = LayoutInflater.from(rows.getContext());
            int count = Math.min(MAX_ROWS, articles.size());
            for (int i = 0; i < count; i++) {
                MinecraftNews.Article article = articles.get(i);
                View row = inflater.inflate(R.layout.item_news_article, rows, false);
                ((TextView) row.findViewById(R.id.news_title)).setText(article.title);
                ((TextView) row.findViewById(R.id.news_date)).setText(article.formatDate());
                ImageView image = row.findViewById(R.id.news_image);
                image.setImageResource(R.drawable.ic_px_news);
                if (article.image != null) {
                    RemoteImageLoader.load(article.image, ROW_IMAGE_PX, bitmap -> {
                        if (bitmap != null) image.setImageBitmap(bitmap);
                    });
                }
                row.setOnClickListener(v -> Tools.openURL(activity, article.url));
                rows.addView(row);
            }
        });
    }
}
