package git.artdeell.mojo.game.platform.cursor;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;

import git.artdeell.mojo.R;

/** Standard cursor shapes the game can ask for. Hotspots are in percent of the image size */
public enum CursorShape {
    ARROW("arrow", R.string.cursor_shape_arrow, R.drawable.img_mouse_pointer_arrow, 0, 0),
    IBEAM("ibeam", R.string.cursor_shape_ibeam, R.drawable.img_mouse_pointer_ibeam, 50, 50),
    CROSSHAIR("crosshair", R.string.cursor_shape_crosshair, R.drawable.img_mouse_pointer_crosshair, 50, 50),
    HAND("hand", R.string.cursor_shape_hand, R.drawable.img_mouse_pointer_link, 30, 0),
    HRESIZE("hresize", R.string.cursor_shape_hresize, R.drawable.img_mouse_pointer_resize_ew, 50, 50),
    VRESIZE("vresize", R.string.cursor_shape_vresize, R.drawable.img_mouse_pointer_resize_ns, 50, 50),
    ALL_RESIZE("all_resize", R.string.cursor_shape_all_resize, R.drawable.img_mouse_pointer_resize_move, 50, 50),
    NOT_ALLOWED("not_allowed", R.string.cursor_shape_not_allowed, R.drawable.img_mouse_pointer_not_allowed, 50, 50);

    public final String key;
    public final int title, pointer, hotX, hotY;

    CursorShape(String key, @StringRes int title, @DrawableRes int pointer, int hotX, int hotY) {
        this.key = key;
        this.title = title;
        this.pointer = pointer;
        this.hotX = hotX;
        this.hotY = hotY;
    }

    public String pathPref() {
        return "pointer_icon_path_" + key;
    }

    public String hotXPref() {
        return "pointer_hotspot_x_" + key;
    }

    public String hotYPref() {
        return "pointer_hotspot_y_" + key;
    }
}
