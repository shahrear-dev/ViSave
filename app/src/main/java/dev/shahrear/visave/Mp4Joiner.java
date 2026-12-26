package dev.shahrear.visave;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/** Copy compressed audio and video without re-encoding either track. */
final class Mp4Joiner {
    private Mp4Joiner() {}

    private static MediaFormat select(MediaExtractor source, File file, String prefix) throws IOException {
        source.setDataSource(file.getAbsolutePath());
        for (int i = 0; i < source.getTrackCount(); i++) {
            MediaFormat format = source.getTrackFormat(i);
            if (format.getString(MediaFormat.KEY_MIME).startsWith(prefix)) {
                source.selectTrack(i);
                return format;
            }
        }
        throw new IOException("Missing " + prefix + " track");
    }

    // Extractors can expose extra device-specific fields that the MP4 writer rejects.
    // Copy only the track description and the codec initialization data.
    private static MediaFormat outputFormat(MediaFormat source, boolean isVideo) {
        String mime = source.getString(MediaFormat.KEY_MIME);
        MediaFormat output = isVideo
                ? MediaFormat.createVideoFormat(mime, source.getInteger(MediaFormat.KEY_WIDTH),
                        source.getInteger(MediaFormat.KEY_HEIGHT))
                : MediaFormat.createAudioFormat(mime, source.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                        source.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        for (int i = 0; i < 3; i++) {
            String key = "csd-" + i;
            if (source.containsKey(key)) output.setByteBuffer(key, source.getByteBuffer(key).duplicate());
        }
        return output;
    }

    static void join(File picture, File sound, File dest, BooleanSupplier cancelled) throws IOException {
        MediaExtractor video = new MediaExtractor();
        MediaExtractor audio = new MediaExtractor();
        MediaMuxer out = null;
        try {
            MediaFormat vf = select(video, picture, "video/");
            MediaFormat af = select(audio, sound, "audio/");
            out = new MediaMuxer(dest.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int v = out.addTrack(outputFormat(vf, true));
            int a = out.addTrack(outputFormat(af, false));
            if (vf.containsKey(MediaFormat.KEY_ROTATION)) out.setOrientationHint(vf.getInteger(MediaFormat.KEY_ROTATION));
            out.start();
            ByteBuffer data = ByteBuffer.allocateDirect(4 * 1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            long firstV = video.getSampleTime(), firstA = audio.getSampleTime();
            // AAC encoder delay can put the first packet before time zero.
            if (video.getSampleTrackIndex() < 0 || audio.getSampleTrackIndex() < 0)
                throw new IOException("Empty track");
            long origin = Math.min(firstV, firstA);
            while (video.getSampleTrackIndex() >= 0 || audio.getSampleTrackIndex() >= 0) {
                if (cancelled.getAsBoolean()) throw new InterruptedIOException();
                boolean takeVideo = audio.getSampleTrackIndex() < 0 || (video.getSampleTrackIndex() >= 0
                        && video.getSampleTime() <= audio.getSampleTime());
                MediaExtractor track = takeVideo ? video : audio;
                data.clear();
                int size = track.readSampleData(data, 0);
                if (size < 0) throw new IOException("Incomplete track");
                int flags = (track.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                info.set(0, size, Math.max(0, track.getSampleTime() - origin), flags);
                out.writeSampleData(takeVideo ? v : a, data, info);
                track.advance();
            }
            out.stop();
        } finally {
            video.release();
            audio.release();
            if (out != null) out.release();
        }
    }
}
