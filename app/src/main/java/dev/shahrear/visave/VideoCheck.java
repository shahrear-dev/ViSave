package dev.shahrear.visave;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import java.io.File;
import java.io.IOException;

final class VideoCheck {
    private VideoCheck() {}

    static boolean verify(File file) throws IOException {
        MediaMetadataRetriever media = new MediaMetadataRetriever();
        try {
            media.setDataSource(file.getAbsolutePath());
            String duration = media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (!"yes".equals(media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))
                    || duration == null || Long.parseLong(duration) <= 0) {
                throw new IOException("No video timeline");
            }
            Bitmap frame = media.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) throw new IOException("Cannot decode saved video");
            frame.recycle();
            return "yes".equals(media.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
        } finally {
            media.release();
        }
    }
}
