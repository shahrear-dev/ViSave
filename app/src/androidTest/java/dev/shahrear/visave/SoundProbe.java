package dev.shahrear.visave;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class SoundProbe {
    // Decode to memory only and count samples above the noise floor.
    static int check(Context app, Uri file) throws Exception {
        MediaExtractor source = new MediaExtractor();
        MediaCodec codec = null;
        try {
            source.setDataSource(app, file, null);
            MediaFormat input = null;
            for (int i = 0; i < source.getTrackCount(); i++) {
                MediaFormat current = source.getTrackFormat(i);
                if (current.getString(MediaFormat.KEY_MIME).startsWith("audio/")) {
                    input = current;
                    source.selectTrack(i);
                    break;
                }
            }
            if (input == null) throw new AssertionError("No audio track");
            codec = MediaCodec.createDecoderByType(input.getString(MediaFormat.KEY_MIME));
            codec.configure(input, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int samples = 0;
            boolean eof = false;
            for (int pass = 0; pass < 800; pass++) {
                int in = eof ? -1 : codec.dequeueInputBuffer(10000);
                if (in >= 0) {
                    int bytes = source.readSampleData(codec.getInputBuffer(in), 0);
                    if (bytes < 0) {
                        codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        eof = true;
                    } else {
                        codec.queueInputBuffer(in, 0, bytes, source.getSampleTime(), 0);
                        source.advance();
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 10000);
                if (out >= 0) {
                    ByteBuffer data = codec.getOutputBuffer(out).order(ByteOrder.LITTLE_ENDIAN);
                    while (data.remaining() >= 2) if (Math.abs((int)data.getShort()) > 80) samples++;
                    codec.releaseOutputBuffer(out, false);
                    if (samples > 4000 || (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            return samples;
        } finally {
            source.release();
            if (codec != null) codec.release();
        }
    }
}
