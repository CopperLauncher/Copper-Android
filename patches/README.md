Patches for submodules. Files are named `<submodule>-<description>.patch` and are applied inside
that submodule by `patches/apply.sh`, which the CI workflow runs right after checkout. Run it
yourself after `git submodule update --init`.

- `mojoexec-frame-counter.patch`: a frame counter in libmojoexec, the library the launcher, GLFW and
  SDL all link. `mojoexec_frame_presented()` bumps it, `mojoexec_get_frame_count()` reads it.
- `glfw-frame-counter.patch`, `sdl-frame-counter.patch`: call `mojoexec_frame_presented()` after every
  presented EGL frame. The in-game FPS counter reads the counter. Vulkan presents are added by
  `mojoexec/vulkan_fps.c`, reached through `jvm_hooks/lwjgl_dlopen_hook.c` and
  `SDL_Vulkan_GetVkGetInstanceProcAddr()`, which both return the same wrapper.

If you applied an older version of these patches, reset the submodules first:
`git -C glfw checkout . && git -C sdl checkout . && git -C mojoexec checkout .`
- `glfw-standard-cursor.patch`: reports the standard cursor shape picked by the game to the launcher.
- `sdl-system-cursor.patch`: does the same for SDL system cursors.
