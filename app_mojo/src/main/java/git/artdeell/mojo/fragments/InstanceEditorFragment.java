package git.artdeell.mojo.fragments;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.extra.ExtraConstants;
import git.artdeell.mojo.extra.ExtraCore;
import git.artdeell.mojo.game.renderer.RendererCache;
import git.artdeell.mojo.game.renderer.extra.GLESProvider;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.instances.InstanceShortcut;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.modding.modpacks.ExportMrpackDialog;
import git.artdeell.mojo.multirt.MultiRTUtils;
import git.artdeell.mojo.multirt.RTSpinnerAdapter;
import git.artdeell.mojo.multirt.Runtime;
import git.artdeell.mojo.tasks.mojson.MoJsonExtras;
import git.artdeell.mojo.instances.InstanceIconProvider;
import git.artdeell.mojo.instances.RoundedIconDrawable;
import git.artdeell.mojo.utils.profiles.VersionSelectorDialog;
import git.artdeell.mojo.utils.CropperUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class InstanceEditorFragment extends Fragment implements CropperUtils.CropperReceiver {
    public static final String TAG = "InstanceEditorFragment";

    private Instance mInstance;
    private String mSelectedControlLayout;
    private Button mSaveButton, mDeleteButton, mControlSelectButton, mVersionSelectButton, mExportButton, mShortcutButton;
    private Spinner mDefaultRuntime, mDefaultRenderer, mDefaultBackend;
    private EditText mDefaultName, mDefaultJvmArgument;
    private TextView mDefaultVersion, mDefaultControl;
    private ImageView mInstanceIcon;
    private CheckBox mSharedDataCheckbox, mModsCheckCheckbox, mDownloaderCheckbox;
    private MaterialSwitch mAngleSwitch, mSystemAngleSwitch;
    private int mRecommendedIconSize;
    /** Name of the static icon picked in the icon dialog, applied on save. Null when none was picked */
    private String mPendingStaticIcon;
    private final ActivityResultLauncher<?> mCropperLauncher = CropperUtils.registerCropper(this, this);

    private List<String> mRenderNames;
    private List<String> mBackendNames;
    /** Raw preferredGraphicsBackend values written to options.txt, same order as mBackendNames */
    private List<String> mBackendValues;

    public InstanceEditorFragment(){
        super(R.layout.fragment_instance_editor);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        // Paths, which can be changed
        String value = (String) ExtraCore.consumeValue(ExtraConstants.FILE_SELECTOR);
        if(value != null){
            mSelectedControlLayout = value;
        }
        return super.onCreateView(inflater, container, savedInstanceState);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        bindViews(view);

        RendererCache list = RendererCache.getCompatibleRenderers(view.getContext());
        mRenderNames = list.rendererIds;
        List<String> renderList = new ArrayList<>(list.rendererDisplayNames.length + 1);
        renderList.addAll(Arrays.asList(list.rendererDisplayNames));
        renderList.add(view.getContext().getString(R.string.global_default));
        mDefaultRenderer.setAdapter(new ArrayAdapter<>(view.getContext(), R.layout.item_simple_list_1, renderList));

        // Backend spinner (only for MC 26.2+), raw values go to options.txt preferredGraphicsBackend
        mBackendValues = new ArrayList<>(Arrays.asList("default", "vulkan", "opengl"));
        mBackendNames = new ArrayList<>();
        mBackendNames.add(view.getContext().getString(R.string.backend_default));
        mBackendNames.add(view.getContext().getString(R.string.backend_vulkan));
        mBackendNames.add(view.getContext().getString(R.string.backend_opengl));
        ArrayAdapter<String> backendAdapter = new ArrayAdapter<>(view.getContext(), R.layout.item_simple_list_1, mBackendNames);
        mDefaultBackend.setAdapter(backendAdapter);
        mDefaultBackend.setOnTouchListener((v, event) -> {
            if(event.getAction() == MotionEvent.ACTION_UP) {
                openBackendDialog();
                return true;
            }
            return false;
        });
        updateBackendVisibility(view.getContext());

        // Set up behaviors
        mSaveButton.setOnClickListener(v -> {
            InstanceIconProvider.dropIcon(mInstance);
            save();
            Tools.backToMainMenu(requireActivity());
        });

        mExportButton.setOnClickListener(v -> {
            if(mInstance != null) ExportMrpackDialog.show(requireActivity(), mInstance);
        });

        mShortcutButton.setOnClickListener(v -> InstanceShortcut.create(requireContext(), mInstance));

        mModsCheckCheckbox.setOnCheckedChangeListener((v, checked) -> {
            mInstance.disableModsCheck = !checked;
            updateModsCheckText(checked);
        });

        mDownloaderCheckbox.setOnCheckedChangeListener((v, checked) -> {
            mInstance.disableDownloader = !checked;
            updateDownloaderText(checked);
        });

        mDeleteButton.setOnClickListener(v -> {
            DeleteConfirmDialogFragment dialogFragment = new DeleteConfirmDialogFragment();
            dialogFragment.show(getChildFragmentManager(), "delete_dialog_confirm");
        });

        View.OnClickListener controlSelectListener = getControlSelectListener();
        mControlSelectButton.setOnClickListener(controlSelectListener);
        mDefaultControl.setOnClickListener(controlSelectListener);

        // Setup the expendable list behavior
        View.OnClickListener versionSelectListener = getVersionSelectListener();
        mVersionSelectButton.setOnClickListener(versionSelectListener);
        mDefaultVersion.setOnClickListener(versionSelectListener);

        // Set up the icon change click listener
        mInstanceIcon.setOnClickListener(v -> {
            // Fill recommended size on click to ge the most up to date data
            mRecommendedIconSize = Math.max(v.getWidth(), v.getHeight());
            showIconDialog(v.getContext());
        });

        mSharedDataCheckbox.setOnCheckedChangeListener((v,checked) ->{
            mInstance.sharedData = checked;
            int text = R.string.instance_shared_data_off;
            if(checked) text = R.string.instance_shared_data_on;
            mSharedDataCheckbox.setText(text);
        });

        Instance selectedInstance = Instances.loadSelectedInstance();
        Context context = view.getContext();
        if(selectedInstance == null) {
            Toast.makeText(context, R.string.no_instance, Toast.LENGTH_LONG).show();
            getParentFragmentManager().popBackStack();
        }else {
            loadValues(selectedInstance, context);
        }
    }

    /** One choice of the icon dialog, a null name stands for the gallery */
    private static final class IconOption {
        @Nullable final String name;
        @StringRes final int label;
        @DrawableRes final int icon;

        IconOption(@Nullable String name, @StringRes int label, @DrawableRes int icon) {
            this.name = name;
            this.label = label;
            this.icon = icon;
        }
    }

    private void showIconDialog(@NonNull Context context) {
        List<IconOption> options = new ArrayList<>();
        options.add(new IconOption(null, R.string.instance_icon_gallery, R.drawable.ic_nav_gallery));
        options.add(staticIconOption("fabric", R.string.search_filter_fabric));
        options.add(staticIconOption("forge", R.string.search_filter_forge));
        options.add(staticIconOption("quilt", R.string.search_filter_quilt));
        options.add(staticIconOption("neoforge", R.string.search_filter_neoforge));
        options.add(staticIconOption(InstanceIconProvider.FALLBACK_ICON_NAME, R.string.global_default));

        ArrayAdapter<IconOption> adapter = new ArrayAdapter<IconOption>(context, 0, options) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View row = convertView != null ? convertView : LayoutInflater.from(getContext())
                        .inflate(R.layout.item_instance_icon_option, parent, false);
                IconOption option = getItem(position);
                ((ImageView) row.findViewById(R.id.instance_icon_option_image)).setImageResource(option.icon);
                ((TextView) row.findViewById(R.id.instance_icon_option_label)).setText(option.label);
                return row;
            }
        };

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.instance_icon_dialog_title)
                .setAdapter(adapter, (dialog, which) -> {
                    IconOption option = options.get(which);
                    if(option.name == null) CropperUtils.startCropper(mCropperLauncher);
                    else pickStaticIcon(option.name);
                })
                .show();
    }

    private IconOption staticIconOption(String name, @StringRes int label) {
        return new IconOption(name, label, InstanceIconProvider.getStaticIconResource(name));
    }

    private void pickStaticIcon(@NonNull String name) {
        mPendingStaticIcon = name;
        mInstanceIcon.setImageDrawable(InstanceIconProvider.fetchStaticIconByName(getResources(), name));
    }

    private View.OnClickListener getControlSelectListener() {
        return v -> {
            Bundle bundle = new Bundle(3);
            bundle.putBoolean(FileSelectorFragment.BUNDLE_SELECT_FOLDER, false);
            bundle.putString(FileSelectorFragment.BUNDLE_ROOT_PATH, Tools.CTRLMAP_PATH);

            Tools.swapFragment(requireActivity(),
                    FileSelectorFragment.class, FileSelectorFragment.TAG, bundle);
        };
    }

    private View.OnClickListener getVersionSelectListener() {
        return v -> VersionSelectorDialog.open(v.getContext(), false, (id, snapshot)-> {
            mDefaultVersion.setText(id);
            updateBackendVisibility(v.getContext());
        });
    }

    private static String nullToEmpty(String in) {
        if(in == null) return "";
        return in;
    }

    /**
     * Show the backend spinner when the instance version is MC 26.2+.
     */
    private void updateBackendVisibility(Context context) {
        String versionId = MoJsonExtras.normalizeVersionId(mDefaultVersion.getText().toString());
        int visibility = Tools.isMcVersionAtLeast(versionId, 26, 2) ? View.VISIBLE : View.GONE;
        mDefaultBackend.setVisibility(visibility);
        View backendLabel = getView().findViewById(R.id.textView8);
        if(backendLabel != null) backendLabel.setVisibility(visibility);
        View backendArrow = getView().findViewById(R.id.vprof_editor_backend_arrow);
        if(backendArrow != null) backendArrow.setVisibility(visibility);
    }

    private void openBackendDialog() {
        int checked = mDefaultBackend.getSelectedItemPosition();
        if(checked < 0 || checked >= mBackendNames.size()) checked = 0;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.pedit_backend)
                .setSingleChoiceItems(mBackendNames.toArray(new String[0]), checked, (dialog, which) -> {
                    mDefaultBackend.setSelection(which);
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.global_cancel, null)
                .show();
    }

    private void loadValues(@NonNull Instance instance, @NonNull Context context){
        mInstance = instance;
        mInstanceIcon.setImageDrawable(
                InstanceIconProvider.fetchIcon(getResources(), instance)
        );

        // Runtime spinner
        List<Runtime> runtimes = MultiRTUtils.getRuntimes();
        int jvmIndex = -1;
        if(instance.selectedRuntime != null) {
            jvmIndex = runtimes.indexOf(new Runtime(instance.selectedRuntime));
        }
        mDefaultRuntime.setAdapter(new RTSpinnerAdapter(context, runtimes));
        if(jvmIndex == -1) jvmIndex = runtimes.size() - 1;
        mDefaultRuntime.setSelection(jvmIndex);

        // Renderer spinner
        int rendererIndex = mRenderNames.indexOf(instance.getLaunchRenderer());
        if(rendererIndex == -1) {
            rendererIndex = mDefaultRenderer.getAdapter().getCount() - 1;
        }
        mDefaultRenderer.setSelection(rendererIndex);

        mDefaultVersion.setText(instance.versionId);
        updateBackendVisibility(context);
        mDefaultJvmArgument.setText(nullToEmpty(instance.jvmArgs));
        mDefaultName.setText(nullToEmpty(instance.name));
        mDefaultControl.setText(mSelectedControlLayout == null ? nullToEmpty(instance.controlLayout) : mSelectedControlLayout);
        mSharedDataCheckbox.setChecked(instance.sharedData);
        mModsCheckCheckbox.setChecked(!instance.disableModsCheck);
        updateModsCheckText(!instance.disableModsCheck);
        mDownloaderCheckbox.setChecked(!instance.disableDownloader);
        updateDownloaderText(!instance.disableDownloader);

        // Each switch is only shown when its ANGLE libraries can actually be used
        boolean angle = new GLESProvider.ExternalAngleProvider(context).supported();
        boolean systemAngle = new GLESProvider.SystemAngleProvider().supported();
        mAngleSwitch.setVisibility(angle ? View.VISIBLE : View.GONE);
        mSystemAngleSwitch.setVisibility(systemAngle ? View.VISIBLE : View.GONE);
        showAngleState(instance);

        // Backend spinner (only relevant for MC 26.2+)
        if(mDefaultBackend.getVisibility() == View.VISIBLE) {
            int backendIndex = mBackendValues.indexOf(instance.backend);
            if(backendIndex == -1) backendIndex = 0;
            mDefaultBackend.setSelection(backendIndex);
        }
    }

    /** Loads the switches. Listeners are detached so that changing one from code stores nothing */
    private void showAngleState(@NonNull Instance instance) {
        mAngleSwitch.setOnCheckedChangeListener(null);
        mSystemAngleSwitch.setOnCheckedChangeListener(null);
        mAngleSwitch.setChecked(instance.shouldUseAngle());
        mSystemAngleSwitch.setChecked(instance.shouldUseSystemAngle());
        mAngleSwitch.setOnCheckedChangeListener((button, checked) -> {
            mInstance.useAngle = checked;
            if(checked) mInstance.useSystemAngle = false;
            showAngleState(mInstance);
            Toast.makeText(button.getContext(), checked ? R.string.instance_angle_enabled
                    : R.string.instance_angle_disabled, Toast.LENGTH_SHORT).show();
        });
        mSystemAngleSwitch.setOnCheckedChangeListener((button, checked) -> {
            mInstance.useSystemAngle = checked;
            if(checked) mInstance.useAngle = false;
            showAngleState(mInstance);
            Toast.makeText(button.getContext(), checked ? R.string.instance_system_angle_enabled
                    : R.string.instance_system_angle_disabled, Toast.LENGTH_SHORT).show();
        });
    }

    private void bindViews(@NonNull View view){
        mDefaultControl = view.findViewById(R.id.vprof_editor_ctrl_spinner);
        mDefaultRuntime = view.findViewById(R.id.vprof_editor_spinner_runtime);
        mDefaultRenderer = view.findViewById(R.id.vprof_editor_instance_renderer);
        mDefaultBackend = view.findViewById(R.id.vprof_editor_backend_spinner);
        mDefaultVersion = view.findViewById(R.id.vprof_editor_version_spinner);

        mDefaultName = view.findViewById(R.id.vprof_editor_instance_name);
        mDefaultJvmArgument = view.findViewById(R.id.vprof_editor_jre_args);

        mSaveButton = view.findViewById(R.id.vprof_editor_save_button);
        mDeleteButton = view.findViewById(R.id.vprof_editor_delete_button);
        mExportButton = view.findViewById(R.id.vprof_editor_export_button);
        mShortcutButton = view.findViewById(R.id.vprof_editor_shortcut_button);
        mControlSelectButton = view.findViewById(R.id.vprof_editor_ctrl_button);
        mVersionSelectButton = view.findViewById(R.id.vprof_editor_version_button);
        mInstanceIcon = view.findViewById(R.id.vprof_editor_instance_icon);
        mSharedDataCheckbox = view.findViewById(R.id.vprof_editor_data_checkbox_container);
        mModsCheckCheckbox = view.findViewById(R.id.vprof_editor_mods_check_checkbox);
        mDownloaderCheckbox = view.findViewById(R.id.vprof_editor_downloader_checkbox);
        mAngleSwitch = view.findViewById(R.id.vprof_editor_instance_angle);
        mSystemAngleSwitch = view.findViewById(R.id.vprof_editor_instance_system_angle);
    }

    private void updateModsCheckText(boolean checked) {
        mModsCheckCheckbox.setText(checked ? R.string.instance_mods_check_on : R.string.instance_mods_check_off);
    }

    private void updateDownloaderText(boolean checked) {
        mDownloaderCheckbox.setText(checked ? R.string.instance_downloader_on : R.string.instance_downloader_off);
    }

    private void save(){
        //First, check for potential issues in the inputs
        mInstance.versionId = mDefaultVersion.getText().toString();
        mInstance.controlLayout = mDefaultControl.getText().toString();
        mInstance.jvmArgs = mDefaultJvmArgument.getText().toString();

        String newName = mDefaultName.getText().toString();
        if(mInstance.controlLayout.isEmpty()) mInstance.controlLayout = null;
        if(mInstance.jvmArgs.isEmpty()) mInstance.jvmArgs = null;

        Runtime selectedRuntime = (Runtime) mDefaultRuntime.getSelectedItem();
        mInstance.selectedRuntime = (selectedRuntime.name.equals("<Default>") || selectedRuntime.versionString == null)
                ? null : selectedRuntime.name;

        if(mDefaultRenderer.getSelectedItemPosition() == mRenderNames.size()) mInstance.renderer = null;
        else mInstance.renderer = mRenderNames.get(mDefaultRenderer.getSelectedItemPosition());

        if(mDefaultBackend.getVisibility() == View.VISIBLE) {
            int backendIndex = mDefaultBackend.getSelectedItemPosition();
            String rawBackend = (backendIndex >= 0 && backendIndex < mBackendValues.size())
                    ? mBackendValues.get(backendIndex) : "default";
            // "default" is kept after an override so the next launch resets options.txt
            boolean neverSet = "default".equals(rawBackend) && mInstance.backend == null;
            mInstance.backend = neverSet ? null : rawBackend;
        }

        try {
            if(mPendingStaticIcon != null) mInstance.useStaticIcon(mPendingStaticIcon);
            if(!newName.isEmpty() && !newName.equals(mInstance.name))
                Instances.renameInstanceDirectory(mInstance, newName);
            mInstance.name = newName;
            mInstance.write();
        }catch (Exception e) {
            Tools.showErrorRemote(e);
        }
    }

    @Override
    public float getAspectRatio() {
        return 1f;
    }

    @Override
    public int getTargetMaxSide() {
        return mRecommendedIconSize;
    }

    @Override
    public void onCropped(Bitmap contentBitmap) {
        // The new file icon wins over any static icon picked before
        mPendingStaticIcon = null;
        mInstanceIcon.setImageDrawable(new RoundedIconDrawable(new BitmapDrawable(getResources(), contentBitmap)));
        Log.i("bitmap", "w="+contentBitmap.getWidth() +" h="+contentBitmap.getHeight());
        try {
            mInstance.encodeNewIcon(contentBitmap);
        }catch (IOException e) {
            Tools.showErrorRemote(e);
        }
    }

    @Override
    public void onFailed(Exception exception) {
        Tools.showErrorRemote(exception);
    }
}
