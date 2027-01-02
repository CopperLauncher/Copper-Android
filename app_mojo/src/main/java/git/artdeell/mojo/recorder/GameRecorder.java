package git.artdeell.mojo.recorder;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import git.artdeell.mojo.game.GameCursorView;
import git.artdeell.mojo.game.GameView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Records the game picture (and optionally game sound and the microphone) into an MP4 file. One recording at a time. */
@RequiresApi(Build.VERSION_CODES.N)
public final class GameRecorder {
    private static final String TAG = "GameRecorder";
    private static final int FRAME_RATE = 30;
    private static final int MAX_SIDE = 1920;

    private static Session sSession;

    private GameRecorder() {}

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N;
    }

    public static synchronized boolean isRecording() {
        return sSession != null;
    }

    /** @return how long the current recording is, in milliseconds */
    public static synchronized long elapsedMillis() {
        return sSession == null ? 0 : SystemClock.elapsedRealtime() - sSession.startedAt;
    }

    /** @return whether the user asked for game sound and this Android version can capture it */
    public static boolean wantsGameSound(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && RecordingFiles.useGameSound(context);
    }

    /**
     * @param projection needed for game sound, null records without it
     * @return false when the recording could not be started
     */
    public static synchronized boolean start(Context context, GameView gameView,
                                             @Nullable MediaProjection projection) {
        if (sSession != null) return true;
        View source = gameView.getRenderView();
        if (source == null || source.getWidth() == 0 || source.getHeight() == 0) return false;
        Session session = new Session(context.getApplicationContext(), source, gameView.getCursorView(),
                projection);
        if (!session.start()) return false;
        sSession = session;
        return true;
    }

    /**
     * Finishes the current recording.
     * @param exiting true when the process is about to die, so the gallery copy has to finish first
     * @return the saved file, or null when nothing was saved
     */
    @Nullable
    public static synchronized File stop(boolean exiting) {
        Session session = sSession;
        if (session == null) return null;
        sSession = null;
        File file = session.finish();
        if (file != null && RecordingFiles.autoSave(session.context)) {
            if (exiting) {
                Thread copy = new Thread(() -> RecordingFiles.copyToGallery(session.context, file));
                copy.start();
                try {
                    copy.join();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            } else {
                new Thread(() -> RecordingFiles.copyToGallery(session.context, file)).start();
            }
        }
        return file;
    }

    private static final class Session {
        final Context context;
        private final View source;
        private final GameCursorView cursor;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final HandlerThread thread = new HandlerThread("GameRecorder");
        private final Object lock = new Object();
        private Handler worker;
        private final MediaProjection projection;
        private Mp4Writer writer;
        private Surface surface;
        private Bitmap frame;
        private File output;
        private boolean running;
        private long frameStart;
        long startedAt;

        Session(Context context, View source, GameCursorView cursor, @Nullable MediaProjection projection) {
            this.projection = projection;
            this.context = context;
            this.source = source;
            this.cursor = cursor;
        }

        boolean start() {
            int scale = RecordingFiles.resolutionPercent(context);
            float width = source.getWidth() * scale / 100f;
            float height = source.getHeight() * scale / 100f;
            float limit = Math.min(1f, MAX_SIDE / Math.max(width, height));
            // Some video encoders only take multiples of 8
            int videoWidth = Math.round(width * limit) & ~7;
            int videoHeight = Math.round(height * limit) & ~7;

            boolean microphone = RecordingFiles.useMicrophone(context)
                    && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
            output = new File(RecordingFiles.directory(context), "Copper_" + stamp + ".mp4");
            try {
                writer = new Mp4Writer(output, videoWidth, videoHeight, FRAME_RATE, projection, microphone);
                surface = writer.getSurface();
                writer.start();
            } catch (Exception e) {
                Log.e(TAG, "Could not start recording", e);
                output.delete();
                return false;
            }
            frame = Bitmap.createBitmap(videoWidth, videoHeight, Bitmap.Config.ARGB_8888);
            thread.start();
            worker = new Handler(thread.getLooper());
            running = true;
            startedAt = SystemClock.elapsedRealtime();
            worker.post(this::grabFrame);
            return true;
        }

        private void grabFrame() {
            frameStart = SystemClock.uptimeMillis();
            synchronized (lock) {
                if (!running) return;
            }
            if (source instanceof SurfaceView) {
                try {
                    PixelCopy.request((SurfaceView) source, frame, result -> {
                        if (result == PixelCopy.SUCCESS) drawFrame();
                        scheduleNext();
                    }, worker);
                } catch (IllegalArgumentException e) {
                    // The surface is gone for the moment
                    scheduleNext();
                }
            } else {
                // A TextureView may only be read on the UI thread
                main.post(() -> {
                    TextureView texture = (TextureView) source;
                    boolean copied = texture.isAvailable();
                    if (copied) texture.getBitmap(frame);
                    worker.post(() -> {
                        if (copied) drawFrame();
                        scheduleNext();
                    });
                });
            }
        }

        private void drawFrame() {
            synchronized (lock) {
                if (!running || !surface.isValid()) return;
                try {
                    Canvas canvas = surface.lockHardwareCanvas();
                    canvas.drawBitmap(frame, 0, 0, null);
                    canvas.scale((float) canvas.getWidth() / source.getWidth(),
                            (float) canvas.getHeight() / source.getHeight());
                    cursor.drawCursor(canvas);
                    surface.unlockCanvasAndPost(canvas);
                } catch (Exception e) {
                    Log.w(TAG, "Dropped a frame", e);
                }
            }
        }

        private void scheduleNext() {
            worker.postAtTime(this::grabFrame, frameStart + 1000 / FRAME_RATE);
        }

        @Nullable
        File finish() {
            synchronized (lock) {
                running = false;
            }
            thread.quitSafely();
            boolean saved = writer.finish();
            if (projection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                projection.stop();
                context.stopService(new Intent(context, RecorderService.class));
            }
            if (saved) return output;
            output.delete();
            return null;
        }
    }
}
