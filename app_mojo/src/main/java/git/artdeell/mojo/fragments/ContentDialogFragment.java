package git.artdeell.mojo.fragments;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.color.MaterialColors;

import java.io.File;

import git.artdeell.mojo.R;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.modding.modpacks.models.ContentType;
import git.artdeell.mojo.utils.WorldUtils;

/**
 * Manage Content / Browse Content as a dialog, for screens that have no fragment container of
 * their own (the game). It hosts the very same fragments the launcher uses, so mods, resource packs,
 * shader packs, worlds, datapacks and screenshots look and behave exactly like in the launcher.
 * {@link git.artdeell.mojo.Tools#swapFragmentFullScreen} and
 * {@link git.artdeell.mojo.Tools#removeCurrentFragment} route into this dialog while it is open.
 */
public class ContentDialogFragment extends DialogFragment implements ContentPaneHost {
    public static final String TAG = "ContentDialogFragment";
    private static final String ARG_MANAGE = "manage";
    private static final String ARG_TYPE = "type";
    private static final String ARG_WORLD = "world";
    private static final String ARG_FILE = "file";
    private static final String BACK_BROWSE_FROM_MANAGE = "browse_from_manage";

    private boolean mManage;
    private ContentType mType = ContentType.MOD;
    @Nullable private String mWorld;
    private TextView[] mChips;
    private ContentType[] mChipTypes;
    private View mBar;
    private View mChipScroll;
    private View mFilterButton;
    private boolean mTwoPane;
    @Nullable private Runnable mOnDismiss;

    public static void show(@NonNull FragmentActivity activity, boolean manage, @Nullable ContentType type) {
        show(activity, manage, type, null);
    }

    /** @param onDismiss runs once the dialog is closed, e.g. to refresh a file list */
    public static void show(@NonNull FragmentActivity activity, boolean manage, @Nullable ContentType type,
                            @Nullable Runnable onDismiss) {
        show(activity, manage, type, null, onDismiss);
    }

    /** @param world world whose datapacks are meant when the type is DATAPACK, null to ask */
    public static void show(@NonNull FragmentActivity activity, boolean manage, @Nullable ContentType type,
                            @Nullable String world, @Nullable Runnable onDismiss) {
        FragmentManager manager = activity.getSupportFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        ContentDialogFragment fragment = new ContentDialogFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_MANAGE, manage);
        args.putString(ARG_TYPE, (type != null ? type : ContentType.MOD).name());
        if (world != null) args.putString(ARG_WORLD, world);
        fragment.setArguments(args);
        fragment.mOnDismiss = onDismiss;
        fragment.show(manager, TAG);
    }

    /**
     * Browse Content for the type, with the page of an installed file already opened on top of it.
     * Back goes to the browse screen, closing it returns to whoever called.
     */
    public static void showForFile(@NonNull FragmentActivity activity, @NonNull ContentType type,
                                   @NonNull File file, @Nullable String world, @Nullable Runnable onDismiss) {
        FragmentManager manager = activity.getSupportFragmentManager();
        if (manager.isStateSaved() || manager.findFragmentByTag(TAG) != null) return;
        ContentDialogFragment fragment = new ContentDialogFragment();
        Bundle args = new Bundle();
        args.putBoolean(ARG_MANAGE, false);
        args.putString(ARG_TYPE, type.name());
        args.putString(ARG_FILE, file.getAbsolutePath());
        if (world != null) args.putString(ARG_WORLD, world);
        fragment.setArguments(args);
        fragment.mOnDismiss = onDismiss;
        fragment.show(manager, TAG);
    }

    /** @return the dialog while it is open, null otherwise */
    @Nullable
    public static ContentDialogFragment current(@NonNull FragmentActivity activity) {
        Fragment fragment = activity.getSupportFragmentManager().findFragmentByTag(TAG);
        return fragment instanceof ContentDialogFragment && fragment.isAdded()
                ? (ContentDialogFragment) fragment : null;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle args = requireArguments();
        mManage = args.getBoolean(ARG_MANAGE, false);
        mType = ContentType.valueOf(args.getString(ARG_TYPE, ContentType.MOD.name()));
        mWorld = args.getString(ARG_WORLD, null);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) goBack();
            return true;
        });
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.dialog_content_host, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        mTwoPane = view.findViewById(R.id.left_pane_container) != null;
        if (mTwoPane) {
            getChildFragmentManager().addOnBackStackChangedListener(this::updateChrome);
            // Same start as the launcher: the picker on the left, the first screen on the right
            if (getChildFragmentManager().findFragmentById(R.id.left_pane_container) == null) openPicker();
            if (savedInstanceState == null) {
                select(mType);
                openFileIfAsked();
            }
            return;
        }
        mBar = view.findViewById(R.id.content_host_bar);
        mChipScroll = view.findViewById(R.id.content_host_chips);
        mFilterButton = view.findViewById(R.id.content_host_filter);
        view.findViewById(R.id.content_host_back).setOnClickListener(v -> goBack());

        mChips = new TextView[]{
                view.findViewById(R.id.content_host_mods),
                view.findViewById(R.id.content_host_resourcepacks),
                view.findViewById(R.id.content_host_shaderpacks),
                view.findViewById(R.id.content_host_worlds),
                view.findViewById(R.id.content_host_datapacks),
                view.findViewById(R.id.content_host_screenshots)};
        mChipTypes = new ContentType[]{ContentType.MOD, ContentType.RESOURCE_PACK, ContentType.SHADER_PACK,
                ContentType.WORLD, ContentType.DATAPACK, ContentType.SCREENSHOT};
        for (int i = 0; i < mChips.length; i++) {
            ContentType type = mChipTypes[i];
            mChips[i].setOnClickListener(v -> {
                if (type != mType) select(type);
            });
        }
        // Screenshots can only be managed, there is nothing to browse
        mChips[mChips.length - 1].setVisibility(mManage ? View.VISIBLE : View.GONE);
        highlightChip();

        if (mManage) {
            mFilterButton.setOnClickListener(v -> ContentFilterDialog.show(requireContext(),
                    Instances.getSelectedInstanceKey(), (version, loader) -> Toast.makeText(requireContext(),
                            getString(R.string.manage_mods_filter_active, version, loader),
                            Toast.LENGTH_SHORT).show()));
        }

        getChildFragmentManager().addOnBackStackChangedListener(this::updateChrome);
        if (savedInstanceState == null) {
            select(mType);
            openFileIfAsked();
        }
        updateChrome();
    }

    private void openFileIfAsked() {
        String file = requireArguments().getString(ARG_FILE, null);
        if (file != null) ContentPageOpener.open(requireActivity(), new File(file), mType, mWorld);
    }

    /** Landscape: Manage or Browse Content's picker, in the left pane */
    private void openPicker() {
        Bundle args = new Bundle();
        args.putBoolean(ContentPickerFragment.ARG_MANAGE, mManage);
        getChildFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.left_pane_container, ContentPickerFragment.class, args, ContentPickerFragment.TAG)
                .commit();
    }

    @Override
    public boolean isTwoPane() {
        return mTwoPane;
    }

    @Override
    public void selectContentType(boolean manage, ContentType contentType) {
        mManage = manage;
        select(contentType);
    }

    @Override
    public void openContentDetail() {
        if (!mTwoPane) return;
        FragmentManager manager = getChildFragmentManager();
        int count = manager.getBackStackEntryCount();
        if (count > 0 && ContentDetailFragment.TAG.equals(manager.getBackStackEntryAt(count - 1).getName())) return;
        androidx.fragment.app.FragmentTransaction transaction = manager.beginTransaction().setReorderingAllowed(true);
        Fragment left = manager.findFragmentById(R.id.left_pane_container);
        Fragment right = manager.findFragmentById(R.id.right_pane_container);
        if (left != null) transaction.hide(left);
        if (right != null) transaction.hide(right);
        transaction
                .add(R.id.left_pane_container, ContentDetailFragment.class,
                        ContentDetailFragment.args(ContentDetailFragment.MODE_LEFT), ContentDetailFragment.TAG)
                .add(R.id.right_pane_container, ContentDetailFragment.class,
                        ContentDetailFragment.args(ContentDetailFragment.MODE_RIGHT), ContentDetailFragment.TAG_RIGHT)
                .addToBackStack(ContentDetailFragment.TAG)
                .commit();
    }

    @Override
    public boolean openBrowseFromManage(@NonNull Bundle searchArgs, @NonNull String tag) {
        if (!mTwoPane) return false;
        Bundle pickerArgs = new Bundle();
        pickerArgs.putBoolean(ContentPickerFragment.ARG_MANAGE, false);
        pickerArgs.putBoolean(ContentPickerFragment.ARG_FROM_MANAGE, true);
        getChildFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.left_pane_container, ContentPickerFragment.class, pickerArgs, ContentPickerFragment.TAG)
                .replace(R.id.right_pane_container, ModsSearchFragment.class, searchArgs, tag)
                .addToBackStack(BACK_BROWSE_FROM_MANAGE)
                .commit();
        return true;
    }

    @Override
    public void leaveBrowseFromManage() {
        getChildFragmentManager().popBackStack(BACK_BROWSE_FROM_MANAGE, FragmentManager.POP_BACK_STACK_INCLUSIVE);
    }

    /** The picker's back button closes the dialog, there is no home screen under it */
    @Override
    public void clearRightPane() {
        dismissAllowingStateLoss();
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        Window window = dialog != null ? dialog.getWindow() : null;
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        TypedValue animations = new TypedValue();
        if (requireContext().getTheme().resolveAttribute(R.attr.copperDialogAnimations, animations, true)
                && animations.resourceId != 0) {
            window.setWindowAnimations(animations.resourceId);
        }
        float density = getResources().getDisplayMetrics().density;
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int screenHeight = getResources().getDisplayMetrics().heightPixels;
        int width = Math.min(Math.round(density * (landscape ? 880 : 640)),
                Math.round(screenWidth * (landscape ? 0.82f : 0.94f)));
        int height = landscape ? Math.round(screenHeight * 0.84f)
                : Math.min(Math.round(density * 760), Math.round(screenHeight * 0.82f));
        window.setLayout(width, height);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    @Override
    public void onDismiss(@NonNull DialogInterface dialog) {
        super.onDismiss(dialog);
        Runnable callback = mOnDismiss;
        mOnDismiss = null;
        if (callback != null) callback.run();
    }

    private void select(ContentType type) {
        mType = type;
        highlightChip();
        getChildFragmentManager().popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        if (!mManage) {
            Bundle args = new Bundle();
            MainMenuFragment.populateModStoreArgs(requireContext(), args, type);
            if (type == ContentType.DATAPACK && mWorld != null) {
                args.putString(ModsSearchFragment.ARG_TARGET_WORLD, mWorld);
            }
            replaceRoot(ModsSearchFragment.class, ModsSearchFragment.TAG + ":" + type.name(), args);
        } else if (type == ContentType.WORLD) {
            replaceRoot(ManageWorldsFragment.class, ManageWorldsFragment.TAG, new Bundle());
        } else if (type == ContentType.SCREENSHOT) {
            replaceRoot(ManageScreenshotsFragment.class, ManageScreenshotsFragment.TAG, new Bundle());
        } else if (type == ContentType.DATAPACK && mWorld != null) {
            replaceRoot(ManageModsFragment.class, ManageModsFragment.datapackTag(mWorld),
                    ManageModsFragment.datapackArgs(mWorld));
        } else if (type == ContentType.DATAPACK) {
            // Datapacks live inside a world, so the world comes first
            WorldUtils.pickWorld(requireContext(), R.string.datapack_manage_pick_world, world -> {
                if (isAdded() && mType == ContentType.DATAPACK) {
                    replaceRoot(ManageModsFragment.class, ManageModsFragment.datapackTag(world),
                            ManageModsFragment.datapackArgs(world));
                }
            });
        } else {
            Bundle args = new Bundle();
            args.putString(ManageModsFragment.ARG_CONTENT_TYPE, type.name());
            replaceRoot(ManageModsFragment.class, ManageModsFragment.TAG + ":" + type.name(), args);
        }
    }

    private void replaceRoot(Class<? extends Fragment> fragmentClass, String tag, Bundle args) {
        getChildFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.right_pane_container, fragmentClass, args, tag)
                .commit();
    }

    /** Opens a screen on top of the current one, Back returns to it. */
    public void openScreen(Class<? extends Fragment> fragmentClass, @Nullable String tag, @Nullable Bundle args) {
        getChildFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .addToBackStack(fragmentClass.getName())
                .replace(R.id.right_pane_container, fragmentClass, args, tag)
                .commit();
    }

    /** Pops the topmost screen, or closes the dialog when it is on the first one. */
    public void goBack() {
        FragmentManager manager = getChildFragmentManager();
        if (manager.getBackStackEntryCount() > 0) manager.popBackStack();
        else dismissAllowingStateLoss();
    }

    private void highlightChip() {
        if (mChips == null) return;
        int selectedText = MaterialColors.getColor(mChips[0],
                com.google.android.material.R.attr.colorOnSecondaryContainer);
        int normalText = MaterialColors.getColor(mChips[0],
                com.google.android.material.R.attr.colorOnSurfaceVariant);
        for (int i = 0; i < mChips.length; i++) {
            boolean picked = mChipTypes[i] == mType;
            mChips[i].setSelected(picked);
            mChips[i].setTextColor(picked ? selectedText : normalText);
        }
    }

    /** Type chips and filter belong to the first screen, deeper screens bring their own header. */
    private void updateChrome() {
        if (mTwoPane || mBar == null) return;
        FragmentManager manager = getChildFragmentManager();
        boolean root = manager.getBackStackEntryCount() == 0;
        Fragment top = manager.findFragmentById(R.id.right_pane_container);
        mChipScroll.setVisibility(root ? View.VISIBLE : View.GONE);
        mFilterButton.setVisibility(root && mManage ? View.VISIBLE : View.GONE);
        // The store has no back button of its own
        mBar.setVisibility(root || top instanceof ModsSearchFragment ? View.VISIBLE : View.GONE);
    }
}
