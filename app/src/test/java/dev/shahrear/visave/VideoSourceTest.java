package dev.shahrear.visave;

import static org.junit.Assert.*;
import org.junit.Test;
import okhttp3.*;

public class VideoSourceTest {
    private final OkHttpClient client = new OkHttpClient.Builder().addInterceptor(chain -> {
        String path = chain.request().url().encodedPath();
        String body = "<html>Sign in</html>";
        String type = "text/html";
        if (path.equals("/page")) body = "<video><source src='/file?key=one&amp;v=2'></video>";
        if (path.equals("/meta")) body = "<meta property='og:video' content='/file'>";
        if (path.equals("/file")) {
            body = "0000ftypmp42abcdefgh";
            type = "application/octet-stream";
        }
        if (path.equals("/playlist")) body = "#EXTM3U";
        return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .message("OK").code(path.equals("/private") ? 403 : 200)
                .header("Content-Type", type).body(ResponseBody.create(body, MediaType.get(type))).build();
    }).build();

    @Test public void supportsDirectAndEmbeddedVideo() throws Exception {
        assertEquals("video/mp4", VideoSource.resolve(client, "https://example.org/file").mime);
        VideoSource page = VideoSource.resolve(client, "https://example.org/page");
        assertEquals("https://example.org/file?key=one&v=2", page.url);
        assertEquals("file-42.mp4", page.filename(42));
        assertEquals("mp4", VideoSource.resolve(client, "https://example.org/meta").extension);
    }

    @Test public void rejectsNonVideoAndPrivatePages() {
        for (String path : new String[]{"fake.mp4", "playlist"})
            assertThrows(VideoSource.Unsupported.class, () -> VideoSource.resolve(client, "https://example.org/" + path));
        assertThrows(VideoSource.Unavailable.class, () -> VideoSource.resolve(client, "https://example.org/private"));
        for (String input : new String[]{"file:///video.mp4", "http://example.org/x", "https://name:pwd@example.org", " "})
            assertThrows(IllegalArgumentException.class, () -> VideoSource.parse(input));
    }
}
