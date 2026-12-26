package git.artdeell.mojo.game.renderer.impl;

import android.content.Context;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.game.renderer.def.Renderers;
import git.artdeell.mojo.utils.JREUtils;
import git.artdeell.mojo.utils.plugins.LibraryPlugin;

import java.io.File;
import java.util.Map;

public class MGRenderSpec extends GLESRenderSpec {
    static void putMgAngleDir(Context context, Map<String, String> envMap) {
        LibraryPlugin angle = LibraryPlugin.discoverPlugin(context, LibraryPlugin.ID_ANGLE_PLUGIN);
        if (angle != null) envMap.put("MG_ANGLE_DIR", angle.getLibraryPath());
    }
    public boolean compatibleDevice(Context context) {
        return JREUtils.getDetectedVersion() >= 3 && new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
    }
    public String name() {
        return "MG-ES";
    }

    public int displayName() {
        return R.string.mcl_setting_renderer_mobileglues;
    }

    public void setupEnvironment(Context context, Map<String, String> envMap) {
        envMap.put("MG_DIR_PATH", Tools.DIR_DATA + "/MobileGlues");
        putMgAngleDir(context, envMap);
    }

    public String tag() {
        return Renderers.MOBILEGLUES_RENDERER;
    }

    public String library() {
        return "libmobileglues.so";
    }

    protected int glesVersion() {
        return 3;
    }

}
