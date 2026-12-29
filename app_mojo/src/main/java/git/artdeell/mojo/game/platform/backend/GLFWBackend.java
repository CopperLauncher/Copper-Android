package git.artdeell.mojo.game.platform.backend;


import android.view.MotionEvent;
import android.view.Surface;

import git.artdeell.mojo.LwjglGlfwKeycode;
import git.artdeell.mojo.game.platform.Platform;
import git.artdeell.mojo.game.platform.cursor.CursorShape;

import git.artdeell.dnbootstrap.glfw.GLFW;
import git.artdeell.dnbootstrap.glfw.GLFWCursor;

/**
 * GLFW Platform implementation
 */
public class GLFWBackend implements PlatformBackend {
    public GLFWBackend() {
        // GLFW on the main game we support does not send events to center the cursor on grab loss
        GLFW.setGrabListener(isGrabbing ->  {
            if(!isGrabbing) Platform.resetCursorPosition();
            Platform.grabStateChanged(isGrabbing);
        });
        GLFW.setPositionCallback(Platform::setCursorPosition);
        GLFW.setCursorCallback(new GLFW.CursorCallback() {
            @Override
            public void onCursorUse(GLFWCursor cursor) {
                if (cursor != null)
                    Platform.setCursor(cursor.getBitmap(), cursor.getXhot(), cursor.getYhot());
                else Platform.setCursor(null, 0, 0);
            }

            @Override
            public void onStandardCursorUse(int shape) {
                Platform.setStandardCursor(toCursorShape(shape));
            }
        });
    }

    private static CursorShape toCursorShape(int shape) {
        switch (shape) {
            case 0x36001: return CursorShape.ARROW;
            case 0x36002: return CursorShape.IBEAM;
            case 0x36003: return CursorShape.CROSSHAIR;
            case 0x36004: return CursorShape.HAND;
            case 0x36005: return CursorShape.HRESIZE;
            case 0x36006: return CursorShape.VRESIZE;
            case 0x36007:
            case 0x36008:
            case 0x36009: return CursorShape.ALL_RESIZE;
            case 0x3600A: return CursorShape.NOT_ALLOWED;
            default: return null;
        }
    }

    @Override
    public void surfaceCreated(Surface surface) {
        GLFW.nativeSurfaceCreated(surface);
    }

    @Override
    public void surfaceUpdated() {
        GLFW.nativeSurfaceUpdated();
    }

    @Override
    public void surfaceDestroyed() {
        GLFW.nativeSurfaceDestroyed();
    }

    @Override
    public void sendMousePosition(double x, double y, boolean relative) {
        GLFW.sendMousePosition0(x, y);
    }

    @Override
    public void sendMouseButtonEvent(int button, int action, int mods) {
        int glfwButton;
        switch (button) {
            case MotionEvent.BUTTON_PRIMARY:
                glfwButton = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT;
                break;
            case MotionEvent.BUTTON_SECONDARY:
                glfwButton = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT;
                break;
            case MotionEvent.BUTTON_TERTIARY:
                glfwButton = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_MIDDLE;
                break;
            case MotionEvent.BUTTON_BACK:
                glfwButton = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_4;
                break;
            case MotionEvent.BUTTON_FORWARD:
                glfwButton = LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_5;
                break;
            default:
                glfwButton = 0;
        }
        GLFW.sendMouseEvent(glfwButton, action, mods);
    }

    @Override
    public boolean sendKeyEvent(int key, int state, int mods, char codepoint) {
        return GLFW.sendRawKeyEvent(key, state, mods, codepoint);
    }

    @Override
    public boolean sendKeyEvent(int key, int state, int mods) {
        return GLFW.sendRawKeyEvent(key, state, mods, (char) 0);
    }

    @Override
    public boolean sendKeyEvent(int key, boolean state, int mods) {
        return GLFW.sendRawKeyEvent(key, state ? 1 : 0, mods, (char) 0);
    }

    @Override
    public void sendScrollEvent(double x, double y) {
        GLFW.sendScrollEvent(x, y);
    }

    @Override
    public void sendBulkUnicodeEvent(String text, int mods) {
        GLFW.sendBulkUnicodeEvent(text, mods);
    }

    @Override
    public String backendName() {
        return "GLFW";
    }

    @Override
    public void setHovered(boolean hovered) {
        GLFW.nativeSetWindowAttribs(GLFW.GLFW_HOVERED, hovered);
    }

    @Override
    public void setVisible(boolean visible) {
        GLFW.nativeSetWindowAttribs(GLFW.GLFW_VISIBLE, visible);
    }
}
