package git.artdeell.mojo.fragments;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import git.artdeell.mojo.modding.modpacks.models.ContentType;

/**
 * A fragment with a left and a right pane that the content screens (picker, manage, store and
 * detail) live in, in landscape: the launcher's main menu and the content dialog.
 */
public interface ContentPaneHost {
    /** @return whether the two panes are on screen */
    boolean isTwoPane();

    /** Content type buttons of the picker in the left pane */
    void selectContentType(boolean manage, ContentType contentType);

    /** Shows the content in the ContentSession, description left and sections right */
    void openContentDetail();

    /** Manage Content's add button: store in the right pane, one Back returns to manage */
    boolean openBrowseFromManage(@NonNull Bundle searchArgs, @NonNull String tag);

    void leaveBrowseFromManage();

    /** Back button of the picker */
    void clearRightPane();

    /** @return the pane host the fragment sits in, null in the single pane layouts */
    @Nullable
    static ContentPaneHost of(@NonNull Fragment fragment) {
        Fragment parent = fragment.getParentFragment();
        return parent instanceof ContentPaneHost && ((ContentPaneHost) parent).isTwoPane()
                ? (ContentPaneHost) parent : null;
    }
}
