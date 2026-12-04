Patches for submodules. Files are named `<submodule>-<description>.patch` and are applied inside
that submodule by `patches/apply.sh`, which the CI workflow runs right after checkout. Run it
yourself after `git submodule update --init`.

- `glfw-frame-counter.patch`, `sdl-frame-counter.patch`: export `mojo_swap_count`, bumped after
  every presented EGL frame. The in-game FPS counter reads it.
- `sdl-android-file-dialog.patch`: SDL file dialogs (SDL_ShowOpenFileDialog and friends, used by
  mods such as FBA) open the launcher's built-in file manager in every game, GLFW ones included.
  libmojort publishes its entry points in the `MOJO_DIALOG_API` environment variable.
