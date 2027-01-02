package git.artdeell.mojo.recorder;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.util.Log;

import androidx.annotation.Nullable;

import git.artdeell.mojo.utils.plugins.LibraryPlugin;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Channels;
import java.nio.channels.WritableByteChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Software encoding with the FFmpeg plugin: raw frames are piped into ffmpeg, sound goes to a
 * temporary file and both are joined once the recording stops.
 */
final class FfmpegWriter {
    private static final String TAG = "FfmpegWriter";
    private static final int CHUNK_FRAMES = 1024;

    private final LibraryPlugin plugin;
    private final File output;
    private final File video;
    private final File sound;
    private Process process;
    private WritableByteChannel input;
    private ByteBuffer pixels;
    private AudioRecord game;
    private AudioRecord microphone;
    private Thread soundThread;
    private volatile boolean stopping;

    static boolean isAvailable(Context context) {
        return LibraryPlugin.discoverPlugin(context, LibraryPlugin.ID_FFMPEG_PLUGIN) != null;
    }

    FfmpegWriter(Context context, File output, int width, int height, int frameRate,
                 @Nullable MediaProjection projection, boolean useMicrophone) throws IOException {
        plugin = LibraryPlugin.discoverPlugin(context, LibraryPlugin.ID_FFMPEG_PLUGIN);
        if (plugin == null) throw new IOException("The FFmpeg plugin is not installed");
        this.output = output;
        boolean hasSound = projection != null || useMicrophone;
        video = hasSound ? new File(output.getPath() + ".video") : output;
        sound = hasSound ? new File(output.getPath() + ".pcm") : null;
        try {
            if (projection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                game = Mp4Writer.createPlaybackRecord(projection);
            }
            if (useMicrophone) microphone = Mp4Writer.createMicrophoneRecord();

            List<String> arguments = new ArrayList<>(Arrays.asList("-y", "-f", "rawvideo",
                    "-pixel_format", "rgba", "-video_size", width + "x" + height,
                    "-use_wallclock_as_timestamps", "1", "-i", "pipe:0",
                    "-an", "-r", String.valueOf(frameRate), "-pix_fmt", "yuv420p"));
            // Not every build of the plugin has x264, MPEG-4 is built into ffmpeg itself
            if (run("-hide_banner", "-encoders").contains("libx264")) {
                arguments.addAll(Arrays.asList("-c:v", "libx264", "-preset", "ultrafast", "-crf", "23"));
            } else {
                arguments.addAll(Arrays.asList("-c:v", "mpeg4", "-q:v", "4"));
            }
            arguments.addAll(Arrays.asList("-f", "mp4", video.getPath()));
            process = builder(arguments.toArray(new String[0])).start();
            drain(process);
            input = Channels.newChannel(process.getOutputStream());
            pixels = ByteBuffer.allocateDirect(width * height * 4);
            if (hasSound) startSound();
        } catch (IOException | RuntimeException e) {
            releaseRecords();
            if (process != null) process.destroy();
            throw e;
        }
    }

    private ProcessBuilder builder(String... arguments) {
        List<String> command = new ArrayList<>();
        command.add(plugin.resolveAbsolutePath("libffmpeg.so"));
        command.addAll(Arrays.asList(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().put("LD_LIBRARY_PATH", plugin.getLibraryPath());
        return builder;
    }

    /** Runs a short ffmpeg command and returns what it printed */
    private String run(String... arguments) throws IOException {
        Process command = builder(arguments).start();
        StringBuilder text = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(command.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) text.append(line).append('\n');
        }
        if (waitFor(command) != 0) throw new IOException("ffmpeg failed: " + text);
        return text.toString();
    }

    private static int waitFor(Process process) throws IOException {
        try {
            return process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    /** ffmpeg stalls when nobody reads its log */
    private static void drain(Process process) {
        new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) Log.d(TAG, line);
            } catch (IOException ignored) {
                // The process is gone
            }
        }, "RecorderFfmpegLog").start();
    }

    void write(Bitmap frame) throws IOException {
        pixels.clear();
        frame.copyPixelsToBuffer(pixels);
        pixels.flip();
        while (pixels.hasRemaining()) input.write(pixels);
        process.getOutputStream().flush();
    }

    private void startSound() {
        if (game != null) game.startRecording();
        if (microphone != null) microphone.startRecording();
        soundThread = new Thread(() -> {
            short[] mix = new short[CHUNK_FRAMES * 2];
            short[] voice = new short[CHUNK_FRAMES];
            ByteBuffer bytes = ByteBuffer.allocate(mix.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            try (OutputStream file = new FileOutputStream(sound)) {
                while (!stopping) {
                    if (game == null) Arrays.fill(mix, (short) 0);
                    else if (game.read(mix, 0, mix.length) != mix.length) break;
                    if (microphone != null) {
                        if (microphone.read(voice, 0, voice.length) != voice.length) break;
                        for (int i = 0; i < mix.length; i++) {
                            int sum = mix[i] + voice[i / 2];
                            mix[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sum));
                        }
                    }
                    bytes.clear();
                    bytes.asShortBuffer().put(mix);
                    file.write(bytes.array());
                }
            } catch (IOException e) {
                Log.e(TAG, "Could not write the sound", e);
            }
        }, "RecorderSound");
        soundThread.start();
    }

    /**
     * Closes the picture and the sound. Call after the last {@link #write}.
     * @return false when there is no usable video
     */
    boolean finish() {
        stopping = true;
        if (soundThread != null) {
            try {
                soundThread.join(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        releaseRecords();
        try {
            process.getOutputStream().close();
            return waitFor(process) == 0 && video.length() > 0;
        } catch (IOException e) {
            Log.e(TAG, "ffmpeg did not finish the video", e);
            process.destroy();
            return false;
        }
    }

    /** Joins picture and sound, which takes a while for long videos */
    void mergeSound() {
        if (sound == null) return;
        try {
            run("-y", "-i", video.getPath(), "-f", "s16le", "-ar", "44100", "-ac", "2", "-i", sound.getPath(),
                    "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "-shortest", output.getPath());
            video.delete();
        } catch (IOException e) {
            Log.e(TAG, "Could not add the sound", e);
            // Keep the picture rather than losing the recording
            output.delete();
            video.renameTo(output);
        }
        sound.delete();
    }

    void discard() {
        video.delete();
        if (sound != null) sound.delete();
    }

    private void releaseRecords() {
        if (game != null) game.release();
        if (microphone != null) microphone.release();
        game = null;
        microphone = null;
    }
}
