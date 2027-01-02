package git.artdeell.mojo.recorder;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Process;
import android.util.Log;
import android.view.Surface;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** Encodes the frames drawn on a surface, plus game sound and/or the microphone, into an MP4 file */
@RequiresApi(Build.VERSION_CODES.N)
final class Mp4Writer {
    private static final String TAG = "Mp4Writer";
    private static final int SAMPLE_RATE = 44100;
    private static final int CHUNK_FRAMES = 1024;
    private static final long TIMEOUT_US = 10_000;

    private final MediaMuxer muxer;
    private final List<Sample> pending = new ArrayList<>();
    private MediaCodec video;
    private MediaCodec audio;
    private AudioRecord game;
    private AudioRecord microphone;
    private Surface surface;
    private Thread videoThread;
    private Thread audioThread;
    private volatile boolean stopping;
    private int expectedTracks = 1;
    private int addedTracks;
    private int videoTrack = -1;
    private int audioTrack = -1;
    private boolean muxing;
    private boolean hasVideo;

    private static final class Sample {
        final int track;
        final ByteBuffer data;
        final MediaCodec.BufferInfo info;

        Sample(int track, ByteBuffer data, MediaCodec.BufferInfo info) {
            this.track = track;
            this.data = data;
            this.info = info;
        }
    }

    /** @param projection captures the sound of the game when not null (Android 10+) */
    Mp4Writer(File output, int width, int height, int frameRate,
              @Nullable MediaProjection projection, boolean useMicrophone) throws IOException {
        muxer = new MediaMuxer(output.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            format.setInteger(MediaFormat.KEY_BIT_RATE, width * height * 5);
            format.setInteger(MediaFormat.KEY_FRAME_RATE, frameRate);
            format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            video = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            video.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            surface = video.createInputSurface();

            if (projection != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                game = createPlaybackRecord(projection);
            }
            if (useMicrophone) microphone = createMicrophoneRecord();
            if (game != null || microphone != null) {
                expectedTracks = 2;
                MediaFormat sound = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 2);
                sound.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                sound.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
                sound.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, CHUNK_FRAMES * 4);
                audio = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                audio.configure(sound, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            }
        } catch (IOException | RuntimeException e) {
            release();
            throw e;
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    static AudioRecord createPlaybackRecord(MediaProjection projection) {
        AudioPlaybackCaptureConfiguration config = new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUid(Process.myUid())
                .build();
        int minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        return checkRecord(new AudioRecord.Builder()
                .setAudioPlaybackCaptureConfig(config)
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                        .build())
                .setBufferSizeInBytes(Math.max(minimum, CHUNK_FRAMES * 16))
                .build());
    }

    static AudioRecord createMicrophoneRecord() {
        int minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        return checkRecord(new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(minimum, CHUNK_FRAMES * 8)));
    }

    private static AudioRecord checkRecord(AudioRecord record) {
        if (record.getState() == AudioRecord.STATE_INITIALIZED) return record;
        record.release();
        throw new IllegalStateException("Could not open the audio input");
    }

    /** @return the closest size, no larger than asked, that the hardware encoder handles cleanly */
    static int[] supportedSize(int width, int height) throws IOException {
        MediaCodec codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        try {
            MediaCodecInfo.VideoCapabilities video = codec.getCodecInfo()
                    .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).getVideoCapabilities();
            // Several chips garble the picture unless both sides are whole 16 pixel blocks
            int stepX = Math.max(16, video.getWidthAlignment());
            int stepY = Math.max(16, video.getHeightAlignment());
            for (float scale = 1f; scale > 0.3f; scale *= 0.85f) {
                int w = (int) (width * scale) / stepX * stepX;
                int h = (int) (height * scale) / stepY * stepY;
                if (video.isSizeSupported(w, h)) return new int[]{w, h};
            }
            return new int[]{1280, 720};
        } finally {
            codec.release();
        }
    }

    Surface getSurface() {
        return surface;
    }

    void start() {
        try {
            video.start();
            if (audio != null) {
                audio.start();
                if (game != null) game.startRecording();
                if (microphone != null) microphone.startRecording();
            }
        } catch (RuntimeException e) {
            release();
            throw e;
        }
        videoThread = new Thread(this::drainVideo, "RecorderVideo");
        videoThread.start();
        if (audio != null) {
            audioThread = new Thread(this::recordAudio, "RecorderAudio");
            audioThread.start();
        }
    }

    /** @return false when no picture was written, the file is useless then */
    boolean finish() {
        stopping = true;
        join(audioThread);
        try {
            video.signalEndOfInputStream();
        } catch (IllegalStateException e) {
            Log.w(TAG, "Video encoder already stopped", e);
        }
        join(videoThread);
        boolean saved = false;
        synchronized (this) {
            // The audio track may never have shown up
            if (!muxing && videoTrack >= 0) startMuxer();
            if (muxing) {
                try {
                    muxer.stop();
                    saved = hasVideo;
                } catch (IllegalStateException e) {
                    Log.w(TAG, "Recording had no data", e);
                }
                muxing = false;
            }
        }
        release();
        return saved;
    }

    private static void join(@Nullable Thread thread) {
        if (thread == null) return;
        try {
            thread.join(3000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void release() {
        if (game != null) game.release();
        if (microphone != null) microphone.release();
        if (audio != null) audio.release();
        if (video != null) video.release();
        if (surface != null) surface.release();
        try {
            muxer.release();
        } catch (IllegalStateException e) {
            Log.w(TAG, "Muxer did not close cleanly", e);
        }
    }

    private void drainVideo() {
        try {
            long deadline = 0;
            while (!drain(video, true)) {
                if (!stopping) continue;
                if (deadline == 0) deadline = System.nanoTime() + 2_000_000_000L;
                if (System.nanoTime() > deadline) break;
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "Video encoding failed", e);
        }
    }

    private void recordAudio() {
        short[] mix = new short[CHUNK_FRAMES * 2];
        short[] voice = new short[CHUNK_FRAMES];
        long startUs = 0;
        long frames = 0;
        try {
            while (!stopping) {
                if (game != null) {
                    if (game.read(mix, 0, mix.length) != mix.length) break;
                } else {
                    java.util.Arrays.fill(mix, (short) 0);
                }
                if (microphone != null) {
                    if (microphone.read(voice, 0, voice.length) != voice.length) break;
                    for (int i = 0; i < mix.length; i++) {
                        int sum = mix[i] + voice[i / 2];
                        mix[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sum));
                    }
                }
                if (startUs == 0) startUs = System.nanoTime() / 1000 - CHUNK_FRAMES * 1_000_000L / SAMPLE_RATE;
                int index = audio.dequeueInputBuffer(TIMEOUT_US);
                if (index >= 0) {
                    ByteBuffer input = audio.getInputBuffer(index);
                    input.clear();
                    input.order(ByteOrder.nativeOrder()).asShortBuffer().put(mix);
                    audio.queueInputBuffer(index, 0, mix.length * 2,
                            startUs + frames * 1_000_000L / SAMPLE_RATE, 0);
                }
                frames += CHUNK_FRAMES;
                drain(audio, false);
            }
            int index = audio.dequeueInputBuffer(TIMEOUT_US * 10);
            if (index >= 0) {
                audio.queueInputBuffer(index, 0, 0, startUs + frames * 1_000_000L / SAMPLE_RATE,
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                for (int attempt = 0; attempt < 50 && !drain(audio, false); attempt++);
            }
        } catch (IllegalStateException e) {
            Log.e(TAG, "Audio encoding failed", e);
        }
    }

    /** @return true once the end of the stream was written */
    private boolean drain(MediaCodec codec, boolean isVideo) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int index = codec.dequeueOutputBuffer(info, TIMEOUT_US);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return false;
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                addTrack(codec.getOutputFormat(), isVideo);
                continue;
            }
            if (index < 0) continue;
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                write(codec.getOutputBuffer(index), info, isVideo);
            }
            codec.releaseOutputBuffer(index, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return true;
        }
    }

    private synchronized void addTrack(MediaFormat format, boolean isVideo) {
        if (muxing) return;
        int track = muxer.addTrack(format);
        if (isVideo) videoTrack = track;
        else audioTrack = track;
        if (++addedTracks == expectedTracks) startMuxer();
    }

    private void startMuxer() {
        muxer.start();
        muxing = true;
        for (Sample sample : pending) writeNow(sample.track, sample.data, sample.info);
        pending.clear();
    }

    private synchronized void write(ByteBuffer data, MediaCodec.BufferInfo info, boolean isVideo) {
        int track = isVideo ? videoTrack : audioTrack;
        if (track < 0) return;
        data.position(info.offset);
        data.limit(info.offset + info.size);
        if (muxing) {
            writeNow(track, data, info);
            return;
        }
        // Held back until both tracks are known
        ByteBuffer copy = ByteBuffer.allocate(info.size);
        copy.put(data);
        copy.flip();
        MediaCodec.BufferInfo copyInfo = new MediaCodec.BufferInfo();
        copyInfo.set(0, info.size, info.presentationTimeUs, info.flags);
        pending.add(new Sample(track, copy, copyInfo));
    }

    private void writeNow(int track, ByteBuffer data, MediaCodec.BufferInfo info) {
        muxer.writeSampleData(track, data, info);
        if (track == videoTrack) hasVideo = true;
    }
}
