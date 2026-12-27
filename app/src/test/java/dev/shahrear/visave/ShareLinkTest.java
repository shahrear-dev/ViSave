package dev.shahrear.visave;

import static org.junit.Assert.*;
import org.junit.Test;

public class ShareLinkTest {
    @Test public void youtube() {
        for (String s : new String[]{"youtu.be/jNQXAC9IVRw?si=x", "www.youtube.com/shorts/jNQXAC9IVRw",
                "m.youtube.com/watch?v=jNQXAC9IVRw&list=example"})
            assertEquals("https://www.youtube.com/watch?v=jNQXAC9IVRw", ShareLink.parse("https://" + s).url);
    }
    @Test public void shareTextAndShortUrls() {
        for (String s : new String[]{"www.facebook.com/share/v/abc/", "fb.watch/abc/",
                "www.facebook.com/reel/123", "m.facebook.com/watch/?v=23", "www.facebook.com/user/videos/123/"})
            assertEquals("Facebook", ShareLink.parse("https://" + s).site);
        assertEquals("https://www.instagram.com/reel/abc/", ShareLink.fromText("Watch https://www.instagram.com/reel/abc/?igsh=xyz now"));
        assertEquals("Instagram", ShareLink.parse("https://instagram.com/p/abc/").site);
        for (String s : new String[]{"vm.tiktok.com/foo/", "vt.tiktok.com/abc/",
                "www.tiktok.com/@test/video/1234", "www.tiktok.com/t/foo"})
            assertEquals("TikTok", ShareLink.parse("https://" + s).site);
    }
    @Test public void rejectsProfilesAndLookalikes() {
        assertNull(ShareLink.parse("https://notfacebook.com/reel/123"));
        assertNull(ShareLink.parse("https://youtube.com.example.org/watch?v=12345"));
        assertNull(ShareLink.parse("https://example.org/movie.mp4"));
        assertThrows(IllegalArgumentException.class, () -> ShareLink.parse("https://instagram.com/profile/"));
        assertThrows(IllegalArgumentException.class, () -> ShareLink.parse("https://youtube.com/playlist?list=abc"));
    }
    @Test public void youtubeEmbedAndAttribution() {
        String expected = "https://www.youtube.com/watch?v=jNQXAC9IVRw";
        assertEquals(expected, ShareLink.fromText("Watch “https://www.youtube-nocookie.com/embed/jNQXAC9IVRw”"));
        assertEquals(expected, ShareLink.parse("https://youtube.com/attribution_link?u=%2Fwatch%3Fv%3DjNQXAC9IVRw%26t%3D10").url);
        assertThrows(IllegalArgumentException.class, () -> ShareLink.parse("https://youtube.com:8443/watch?v=jNQXAC9IVRw"));
    }
    @Test public void tiktokCanonicalLinks() {
        for (String path : new String[]{"m.tiktok.com/v/123456.html", "tiktok.com/player/v1/123456",
                "www.tiktok.com/embed/v2/123456", "www.tiktokv.com/share/video/123456/", "tiktok.com/@/video/123456"})
            assertEquals("https://www.tiktok.com/share/video/123456", ShareLink.parse("https://" + path).url);
        assertEquals("https://www.tiktok.com/@test/video/123", ShareLink.fromText("see https://tiktok.com/@test/video/123?lang=en"));
        assertEquals("https://www.tiktok.com/t/ABCD/", ShareLink.parse("https://tiktok.com/t/ABCD/?x=1").url);
        assertThrows(IllegalArgumentException.class, () -> ShareLink.parse("https://www.tiktok.com/@test"));
    }
    @Test public void distinguishesGuestRestrictionsFromNetworkProblems() {
        assertEquals("verification", SocialDownload.classify("Sign in to confirm you’re not a bot","fetch"));
        assertEquals("ip", SocialDownload.classify("Your IP address is blocked from accessing this post","fetch"));
        assertEquals("network", SocialDownload.classify("Request timed out","fetch"));
        assertEquals("login", SocialDownload.classify("Login required", "fetch"));
    }
}
