#include <jni.h>
#include <mojoexec.h>

// Like the window libraries, the launcher reads the counter of libmojoexec: GLFW and SDL bump it after
// every presented OpenGL frame (see patches/), the Vulkan hook in jvm_hooks/lwjgl_dlopen_hook.c on every present.
JNIEXPORT jlong JNICALL
Java_git_artdeell_mojo_game_FpsCounter_nativeSwapCount(JNIEnv *env, jclass clazz) {
    return (jlong) mojoexec_get_frame_count();
}
