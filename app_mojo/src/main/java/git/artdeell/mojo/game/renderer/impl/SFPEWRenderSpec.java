package git.artdeell.mojo.game.renderer.impl;

import android.content.Context;

import git.artdeell.mojo.R;
import git.artdeell.mojo.Tools;
import git.artdeell.mojo.game.renderer.def.Renderers;
import git.artdeell.mojo.instances.Instance;
import git.artdeell.mojo.instances.Instances;
import git.artdeell.mojo.utils.jre.GameRunner;

import java.io.File;
import java.util.Map;

public class SFPEWRenderSpec extends GLESRenderSpec {
    public boolean compatibleDevice(Context context) {
        return new File(Tools.NATIVE_LIB_DIR, this.library()).exists();
    }

    public String name() {
        return "SFPEW";
    }

    public int displayName() {
        return R.string.mcl_setting_renderer_sfpew;
    }

    public void setupEnvironment(Context context, Map<String, String> envMap) {
        // Check if Angelica mod is present
        Instance instance = Instances.loadSelectedInstance();
        File gamedir = instance.getGameDirectory();
        boolean hasAngelica = GameRunner.hasAngelica(gamedir);

        if (!hasAngelica) {
            // SFPEW wraps MobileGlues for better stability but why not LTW? Idk
            envMap.put("SFPEW_EGL", "libmobileglues.so");
            envMap.put("MG_DIR_PATH", Tools.DIR_DATA + "/MobileGlues");
            MGRenderSpec.putMgAngleDir(context, envMap);
        }
        // If Angelica is present, don't set SFPEW_EGL (Angelica provides its own FPE)
    }

    public String tag() {
        return Renderers.SFPEW_RENDERER;
    }

    public String library() {
        return "libSimpleFPEWrapper.so";
    }

    protected int glesVersion() {
        return 3;
    }
}
