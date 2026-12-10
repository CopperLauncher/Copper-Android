package git.artdeell.mojo.game;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Samples the frame counter the patched GLFW and SDL libraries bump on every presented frame
 * and reports frames per second a couple of times per second on the main thread.
 */
public final class FpsCounter {
    public interface Listener {
        void onFps(int fps);
    }

    private static final long INTERVAL_MS = 500;
    private static final boolean LOADED = load();

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Listener mListener;
    private boolean mRunning;
    private long mLastCount;
    private long mLastTime;

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (!mRunning) return;
            long now = SystemClock.elapsedRealtime();
            long count = swapCount();
            long elapsed = Math.max(1, now - mLastTime);
            long frames = Math.max(0, count - mLastCount);
            mLastCount = count;
            mLastTime = now;
            mListener.onFps(Math.round(frames * 1000f / elapsed));
            mHandler.postDelayed(this, INTERVAL_MS);
        }
    };

    public FpsCounter(Listener listener) {
        mListener = listener;
    }

    public void start() {
        if (mRunning) return;
        mRunning = true;
        mLastCount = swapCount();
        mLastTime = SystemClock.elapsedRealtime();
        mHandler.postDelayed(mTick, INTERVAL_MS);
    }

    public void stop() {
        mRunning = false;
        mHandler.removeCallbacks(mTick);
    }

    private static boolean load() {
        try {
            System.loadLibrary("mojort");
            return true;
        } catch (UnsatisfiedLinkError e) {
            return false;
        }
    }

    private static long swapCount() {
        if (!LOADED) return 0;
        try {
            return nativeSwapCount();
        } catch (UnsatisfiedLinkError e) {
            return 0;
        }
    }

    private static native long nativeSwapCount();
}
