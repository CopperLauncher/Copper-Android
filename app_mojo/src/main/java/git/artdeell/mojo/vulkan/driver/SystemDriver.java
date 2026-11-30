package git.artdeell.mojo.vulkan.driver;

/**
 * The Vulkan driver shipped by the Android OS itself. Always available, and the
 * default entry in the driver manager; selecting it needs no package on disk.
 */
public final class SystemDriver implements Driver {
    /** Reserved value of the customVulkanDriver preference for the system driver. */
    public static final String HASH = "system";
    public static final String DRIVER_LIB = "libvulkan.so";

    @Override
    public String getName() {
        return "System";
    }

    @Override
    public String getMainLibrary() {
        // Already in the default library path
        return DRIVER_LIB;
    }

    @Override
    public String getHash() {
        return HASH;
    }
}
