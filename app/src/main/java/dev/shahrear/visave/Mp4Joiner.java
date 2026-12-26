package dev.shahrear.visave;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import androidx.media3.common.util.MediaFormatUtil;
import androidx.media3.container.Mp4OrientationData;
import androidx.media3.muxer.Mp4Muxer;
import androidx.media3.muxer.Muxer;
import androidx.media3.muxer.Muxer.MuxerException;
import java.io.FileOutputStream;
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

    static void join(File picture, File sound, File dest, BooleanSupplier cancelled) throws IOException {
        MediaExtractor video = new MediaExtractor();
        MediaExtractor audio = new MediaExtractor();
        try (FileOutputStream stream = new FileOutputStream(dest)) {
            MediaFormat vf = select(video, picture, "video/");
            MediaFormat af = select(audio, sound, "audio/");
            Mp4Muxer out = new Mp4Muxer.Builder(stream).setSampleCopyEnabled(true).build();
            try {
                Muxer.TrackToken v = out.addTrack(MediaFormatUtil.createFormatFromMediaFormat(vf));
                Muxer.TrackToken a = out.addTrack(MediaFormatUtil.createFormatFromMediaFormat(af));
                if (vf.containsKey(MediaFormat.KEY_ROTATION))
                    out.addMetadataEntry(new Mp4OrientationData(vf.getInteger(MediaFormat.KEY_ROTATION)));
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
                    data.position(0);
                    data.limit(size);
                    out.writeSampleData(takeVideo ? v : a, data, info);
                    track.advance();
                }
            } finally {
                out.close();
            }
        } catch (MuxerException e) {
            throw new IOException("Cannot combine tracks", e);
        } finally {
            video.release();
            audio.release();
        }
    }
}
