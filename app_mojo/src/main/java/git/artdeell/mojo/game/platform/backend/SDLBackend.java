package git.artdeell.mojo.game.platform.backend;

import android.app.Activity;
import android.view.MotionEvent;
import android.view.Surface;

import git.mojo.sdl.input.SDLCursor;
import git.artdeell.mojo.game.platform.cursor.CursorShape;
import git.artdeell.mojo.game.GameView;
import git.artdeell.mojo.game.platform.Platform;

import git.mojo.sdl.SDL;
import git.mojo.sdl.SDLSubsystem;
import git.mojo.sdl.input.SDLControllerManager;
import git.mojo.sdl.input.SDLInputConnection;

/**
 * SDL3 Platform implementation
 */
public class SDLBackend implements PlatformBackend {

    public SDLBackend() {
        SDL.setGrabListener(SDLBackend::handleGrabStateChange);
        SDL.setCursorChangeCallback(new SDLCursor.CursorChangeCallback() {
            @Override
            public void onCursorChange(SDLCursor cursor) {
                if (cursor != null)
                    Platform.setCursor(cursor.getBitmap(), cursor.getXhot(), cursor.getYhot());
                else Platform.setCursor(null, 0, 0);
            }

            @Override
            public void onSystemCursorChange(int systemCursorId) {
                Platform.setStandardCursor(toCursorShape(systemCursorId));
            }
        });
        SDL.setCursorWarpCallback((x, y) ->{
            Platform.setCursorPosition(x, y);
            // Avoid sending a huge delta after the cursor warps
            prevX = Platform.cursorX;
            prevY = Platform.cursorY;
        });
    }

    /** Maps SDL_SystemCursor values */
    private static CursorShape toCursorShape(int id) {
        switch (id) {
            case 1:
            case 23: return CursorShape.IBEAM;
            case 3: return CursorShape.CROSSHAIR;
            case 11:
            case 27:
            case 28: return CursorShape.HAND;
            case 7:
            case 15:
            case 19:
            case 29: return CursorShape.HRESIZE;
            case 8:
            case 13:
            case 17:
            case 30: return CursorShape.VRESIZE;
            case 5:
            case 6:
            case 9:
            case 12:
            case 14:
            case 16:
            case 18:
            case 31: return CursorShape.ALL_RESIZE;
            case 10:
            case 26: return CursorShape.NOT_ALLOWED;
            default: return CursorShape.ARROW;
        }
    }

    private static void handleGrabStateChange(boolean isGrabbing) {
        Platform.grabStateChanged(isGrabbing);
    }

    public static void initialize(Activity activity) {
        SDLSubsystem.initialize();
        SDLSubsystem.setupAllSubsystems(activity);
        SDLControllerManager.initializeDeviceListener();
    }

    @Override
    public void surfaceCreated(Surface surface) {
        if (SDL.getNativeSurface() != null) SDL.onNativeSurfaceDestroyed();
        SDL.setNativeSurface(surface);
        SDL.onNativeSurfaceCreated();
        this.surfaceUpdated(); // Update initial size
        SDL.onNativeSurfaceChanged();
    }

    @Override
    public void surfaceUpdated() {
        int w = GameView.getWindowWidth();
        int h = GameView.getWindowHeight();
        float r = GameView.getWindowRate();
        SDL.nativeSetScreenResolution(w, h, w, h, 1.0f, r);
        SDL.onNativeResize();
    }

    @Override
    public void surfaceDestroyed() {
        SDL.onNativeSurfaceDestroyed();
    }

    private double prevX;
    private double prevY;

    @Override
    public void sendMousePosition(double x, double y, boolean relative) {
        // In grabbing (relative) mode SDL expects relative cursor coordinates with center located at 0,0
        // We need to accumulate a delta between mouse positions to correctly handle such position changes
        double deltaX, deltaY;
        if(relative) {
            deltaX = x - prevX;
            deltaY = y - prevY;
        } else {
            deltaX = x;
            deltaY = y;
        }
        SDL.onNativeMouse(0, MotionEvent.ACTION_MOVE, (float) deltaX, (float) deltaY, relative);
        prevX = x;
        prevY = y;
    }


    @Override
    public void sendMouseButtonEvent(int button, int state, int mods) {
        SDL.onNativeMouseButton(button, state);
    }

    @Override
    public boolean sendKeyEvent(int key, int state, int mods, char codepoint) {
        if (state == 1) {
            if (codepoint != 0) SDLInputConnection.nativeCommitText(String.valueOf(codepoint), 0);
            return SDL.onNativeKeyDown(key);
        } else return SDL.onNativeKeyUp(key);
    }

    @Override
    public boolean sendKeyEvent(int key, int state, int mods) {
        if (state == 1) return SDL.onNativeKeyDown(key);
        else return SDL.onNativeKeyUp(key);
    }

    @Override
    public boolean sendKeyEvent(int key, boolean state, int mods) {
        if (state) return SDL.onNativeKeyDown(key);
        else return SDL.onNativeKeyUp(key);
    }

    @Override
    public void sendScrollEvent(double x, double y) {
        SDL.onNativeMouse(0, MotionEvent.ACTION_SCROLL, (float) x, (float) y, false);
    }

    @Override
    public void sendBulkUnicodeEvent(String text, int mods) {
        SDLInputConnection.nativeCommitText(text, 0);
    }

    @Override
    public String backendName() {
        return "SDL";
    }

    @Override
    public void setHovered(boolean hovered) {
        SDL.nativeFocusChanged(hovered);
    }

    @Override
    public void setVisible(boolean visible) {
        SDL.nativeVisibilityChanged(visible);
    }
}
