package git.artdeell.mojo.recorder;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import git.artdeell.mojo.R;

/** Holds the foreground state Android asks for before the sound of the game can be captured */
@RequiresApi(Build.VERSION_CODES.Q)
public class RecorderService extends Service {
    private static final String EXTRA_CODE = "code";
    private static final String EXTRA_DATA = "data";
    private static final int NOTIFICATION_ID = 0x5EC;

    public interface Callback {
        /** @param projection null when it could not be obtained */
        void onProjection(@Nullable MediaProjection projection);
    }

    private static Callback sCallback;

    /** @param data the result of the screen capture request */
    public static void start(Context context, int resultCode, Intent data, Callback callback) {
        sCallback = callback;
        ContextCompat.startForegroundService(context, new Intent(context, RecorderService.class)
                .putExtra(EXTRA_CODE, resultCode)
                .putExtra(EXTRA_DATA, data));
    }

    @Override
    @SuppressWarnings("deprecation")
    public int onStartCommand(Intent intent, int flags, int startId) {
        Callback callback = sCallback;
        sCallback = null;
        MediaProjection projection = null;
        try {
            Notification notification = new NotificationCompat.Builder(this, "channel_id")
                    .setContentTitle(getString(R.string.recorder_notification))
                    .setSmallIcon(R.drawable.notif_icon)
                    .setOngoing(true)
                    .setSilent(true)
                    .build();
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            Intent data = intent == null ? null : intent.getParcelableExtra(EXTRA_DATA);
            if (data != null) {
                MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
                projection = manager.getMediaProjection(intent.getIntExtra(EXTRA_CODE, 0), data);
            }
        } catch (RuntimeException e) {
            Log.e("RecorderService", "Could not capture the game sound", e);
        }
        if (callback != null) callback.onProjection(projection);
        else stopSelf();
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
