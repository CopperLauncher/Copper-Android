package git.artdeell.mojo.game;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.color.MaterialColors;

import git.artdeell.mojo.R;

/** Rows of the in-game side menu: a tonal 12x12 icon next to the label, same look as the file manager rows. */
public class GameMenuAdapter extends ArrayAdapter<String> {
    private final int[] mIcons;

    /** @param icons drawable per row, 0 or null for a row without an icon */
    public GameMenuAdapter(@NonNull Context context, @NonNull String[] labels, @Nullable int[] icons) {
        super(context, R.layout.item_game_menu, R.id.game_menu_label, labels);
        mIcons = icons;
    }

    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        View row = super.getView(position, convertView, parent);
        ImageView icon = row.findViewById(R.id.game_menu_icon);
        int res = mIcons != null && position < mIcons.length ? mIcons[position] : 0;
        if (res == 0) {
            icon.setVisibility(View.GONE);
            return row;
        }
        boolean destructive = res == R.drawable.ic_px_power;
        icon.setVisibility(View.VISIBLE);
        icon.setImageResource(res);
        icon.setBackgroundTintList(ColorStateList.valueOf(MaterialColors.getColor(row,
                destructive ? R.attr.colorErrorContainer : R.attr.colorSecondaryContainer)));
        icon.setColorFilter(MaterialColors.getColor(row,
                destructive ? R.attr.colorOnErrorContainer : R.attr.colorOnSecondaryContainer));
        return row;
    }
}
