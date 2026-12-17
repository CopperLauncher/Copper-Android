package git.artdeell.mojo.vulkan.ui;


import static git.artdeell.mojo.MojoApplication.sExecutorService;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import git.artdeell.mojo.dialogs.PackageAdapter;
import git.artdeell.mojo.vulkan.DriverManager;
import git.artdeell.mojo.vulkan.driver.BuiltinDriver;
import git.artdeell.mojo.vulkan.driver.DisplayDriver;
import git.artdeell.mojo.vulkan.driver.Driver;
import git.artdeell.mojo.vulkan.driver.SystemDriver;

import git.artdeell.mojo.R;

import java.util.ArrayList;
import java.util.List;

public class DriverViewAdapter extends PackageAdapter<DriverViewAdapter.DriverViewHolder> {
    // Row 0 is always the system driver, the default choice. The bundled built-in
    // driver gets its own row only on devices that actually ship it, then come the
    // installed custom drivers.
    private final boolean hasBuiltin = BuiltinDriver.deviceHasDriver();
    private final int fixedRows = 1 + (hasBuiltin ? 1 : 0);
    private final List<DisplayDriver> displayDrivers = new ArrayList<>();

    void refreshList() {
        displayDrivers.clear();
        for(String hash : DriverManager.getDriverPaths()) {
            DisplayDriver dd = DriverManager.loadDisplayDriver(hash);
            if(dd != null) displayDrivers.add(dd);
        }
    }

    public DriverViewAdapter(DriverConfigDialog dialog) {
        super(dialog);
        refreshList();
    }

    @NonNull
    public DriverViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View recyclableView = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_driver_selector,parent,false);
        return new DriverViewHolder(recyclableView);
    }
    public void onBindViewHolder(@NonNull DriverViewHolder holder, int position) {
        if(position == 0)
            holder.bind(DriverManager.SYSTEM_DRIVER, position);
        else if(hasBuiltin && position == 1)
            holder.bind(DriverManager.DEFAULT_DRIVER, position);
        else
            holder.bind(displayDrivers.get(position - fixedRows), position);
    }
    public int getItemCount() { return displayDrivers.size() + fixedRows; }
    protected DriverViewHolder abstractHolder(View recyclableView) {
        return new DriverViewHolder(recyclableView);
    }
    public boolean isDefault(Driver driver) {
        return DriverManager.isPreferredDriver(driver);
    }
    @SuppressLint("NotifyDataSetChanged") //not a problem, given the typical size of the list
    public void setDefault(Driver driver){
        DriverManager.setPreferredDriver(driver);
        notifyDataSetChanged();
    }

    public class DriverViewHolder extends PackageAdapter.AbstractHolder<Driver> implements View.OnClickListener {
        Driver mCurrentDriver;
        int mCurrentPosition;
        ImageView mIcon;

        public DriverViewHolder(View itemView) {
            super(itemView);
            mIcon = itemView.findViewById(R.id.selector_view_icon);
            setupOnClickListeners();
        }

        @SuppressLint("NotifyDataSetChanged") // same as all the other ones
        private void setupOnClickListeners(){
            mSetDefaultButton.setOnClickListener(v -> {
                // Tapping the driver that is already in use deselects it, falling
                // back to the system driver — no uninstall needed
                if(isDefault(mCurrentDriver)) setDefault(DriverManager.SYSTEM_DRIVER);
                else setDefault(mCurrentDriver);
            });

            mDeleteButton.setOnClickListener(this);
        }

        @SuppressLint("SetTextI18n")
        public void bind(Driver driver, int pos) {
            mCurrentDriver = driver;
            mCurrentPosition = pos;
            updateButtonsVisibility();
            mIcon.setImageResource(R.drawable.ic_px_volcano);
            if(driver instanceof SystemDriver){
                mNameTextView.setText(R.string.driver_system_name);
                mExtraNameTextView.setText(R.string.driver_system_extra_name);
                mDeleteButton.setVisibility(View.GONE);
                mDeleteButton.setClickable(false);
            } else if(driver instanceof BuiltinDriver){
                mNameTextView.setText(R.string.driver_default_name);
                mExtraNameTextView.setText(R.string.driver_default_extra_name);
                mDeleteButton.setVisibility(View.GONE);
                mDeleteButton.setClickable(false);
            } else {
                DisplayDriver display = (DisplayDriver) driver;
                mNameTextView.setText(display.name);
                mExtraNameTextView.setText(display.author + " - " + display.driverVersion);
            }
            boolean isPreferred = isDefault(mCurrentDriver);
            mSetDefaultButton.setEnabled(true);
            mSetDefaultButton.setText(isPreferred ? R.string.driver_config_deselect : R.string.driver_config_use);
        }

        private void updateButtonsVisibility(){
            boolean deletable = mCurrentDriver instanceof DisplayDriver;
            mSetDefaultButton.setVisibility(isEditing() ? View.GONE : View.VISIBLE);
            mDeleteButton.setVisibility(isEditing() && deletable ? View.VISIBLE : View.GONE);
        }

        private void afterDelete(boolean deleted) {
            if(!deleted) {
                Toast.makeText(mContext, R.string.driver_config_remove_failed, Toast.LENGTH_SHORT).show();
                return;
            }
            displayDrivers.remove(mCurrentDriver);
            if(getBindingAdapter() != null) getBindingAdapter().notifyDataSetChanged();
        }

        // Delete driver
        @Override
        public void onClick(View v) {
            if (!(mCurrentDriver instanceof DisplayDriver)) return;
            sExecutorService.execute(() -> mDeleteButton.post(() -> afterDelete(DriverManager.removeDriver(mCurrentDriver.getHash()))));
        }
    }
}
