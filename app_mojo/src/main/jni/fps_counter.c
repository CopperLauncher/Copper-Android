#include <jni.h>
#include <dlfcn.h>

// The GLFW and SDL builds both export mojo_swap_count (see patches/), bumped after every presented
// frame. Whichever backend runs the game is already loaded, so look it up without loading anything.
static unsigned long long read_counter(const char *library) {
    void *handle = dlopen(library, RTLD_NOW | RTLD_NOLOAD);
    if (handle == NULL) return 0;
    volatile unsigned long long *counter = (volatile unsigned long long *) dlsym(handle, "mojo_swap_count");
    unsigned long long value = counter != NULL ? *counter : 0;
    dlclose(handle);
    return value;
}

JNIEXPORT jlong JNICALL
Java_git_artdeell_mojo_game_FpsCounter_nativeSwapCount(JNIEnv *env, jclass clazz) {
    return (jlong) (read_counter("libglfw.so") + read_counter("libSDL3.so"));
}
