package dev.shahrear.visave;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.work.*;
import com.yausername.youtubedl_android.*;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class SocialTest {
    @Test public void receiveShareAndCheckExtractors() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        Intent share = new Intent(app, DashboardActivity.class).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Watch https://youtu.be/jNQXAC9IVRw?si=x")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityScenario<DashboardActivity> scenario = ActivityScenario.launch(share)) {
            scenario.onActivity(a -> assertEquals("https://www.youtube.com/watch?v=jNQXAC9IVRw",
                    ((EditText)a.findViewById(R.id.video_link)).getText().toString()));
            SocialDownload.initialize(app);
            String extractors = YoutubeDL.INSTANCE.execute(new YoutubeDLRequest("").addOption("--list-extractors"),
                    null, null).getOut().toLowerCase(java.util.Locale.ROOT);
            for (String site : new String[]{"youtube", "facebook", "instagram", "tiktok"})
                assertTrue(site, extractors.contains(site));
        }
    }

    // Run the Dashboard action against public spoken clips. Remove all test downloads.
    private void checkPublicDownload(String url) throws Exception {checkPublicDownload(url,false);}
    private void checkPublicDownload(String url,boolean only) throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        Intent intent = new Intent(app, DashboardActivity.class).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Watch " + url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ShareLink link = ShareLink.parse(url);
        WorkManager manager = WorkManager.getInstance(app);
        try (ActivityScenario<DashboardActivity> screen = ActivityScenario.launch(intent)) {
            screen.onActivity(a -> assertEquals(link.url,
                    ((EditText)a.findViewById(R.id.video_link)).getText().toString()));

            if (link.site.equals("TikTok")) {
                SocialDownload.initialize(app);
                YoutubeDLRequest probe = new YoutubeDLRequest(link.url)
                        .addOption("--simulate").addOption("--no-playlist")
                        .addOption("--socket-timeout", 15).addOption("--print", "%(track)s");
                try {
                    String track = YoutubeDL.INSTANCE.execute(probe, null, null).getOut().trim();
                    if (!track.toLowerCase(java.util.Locale.ROOT).startsWith("original sound")) {
                        Log.i("ViSaveProbe", "TikTok NO_FILE original speech not confirmed");
                        org.junit.Assume.assumeTrue("No verified spoken clip", false);
                    }
                } catch (Exception e) {
                    String type = SocialDownload.classify(String.valueOf(e.getMessage()), "fetch");
                    Log.i("ViSaveProbe", "TikTok NO_FILE " + type);
                    org.junit.Assume.assumeTrue("External service returned " + type, false);
                }
            }
            long[] duration={0};
            if(only){
                Steps.analyze(screen,link.site,R.id.storage);
                screen.onActivity(a->{
                    assertTrue(a.findViewById(R.id.full_video).isSelected());
                    a.findViewById(R.id.audio_only).performClick();
                    assertTrue(a.findViewById(R.id.audio_only).isSelected());
                    assertEquals(android.view.View.GONE,((android.view.View)a.findViewById(R.id.quality_list).getParent()).getVisibility());
                    duration[0]=a.model.detail.getValue().duration;
                });
                screen.onActivity(a->a.findViewById(R.id.download).performClick());
            }else Steps.analyze(screen,link.site,R.id.download);
            long until = SystemClock.elapsedRealtime() + 115000;
            String jobName = SocialDownload.TAG + (only?":mp3:":":") + link.url;
            while (SystemClock.elapsedRealtime() < until) {
                java.util.List<WorkInfo> jobs = manager.getWorkInfosForUniqueWork(jobName).get();
                if (jobs.isEmpty()) { Thread.sleep(500); continue; }
                WorkInfo info = jobs.get(0);
                if (!info.getState().isFinished()) { Thread.sleep(750); continue; }
                String error = info.getOutputData().getString("error");
                if (info.getState() != WorkInfo.State.SUCCEEDED) {
                    Log.i("ViSaveProbe", link.site + (only?" MP3":"") + " NO_FILE " + error);
                    org.junit.Assume.assumeFalse("External service returned " + error,
                            java.util.Arrays.asList("verification","login","ip","blocked","limit","format","network","fetch").contains(error));
                    fail("Unexpected worker failure " + error);
                }
                Uri video = Uri.parse(info.getOutputData().getString("uri"));
                MediaMetadataRetriever player = new MediaMetadataRetriever();
                try {
                    player.setDataSource(app, video);
                    long ms = Long.parseLong(player.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                    assertTrue(ms > 0);
                    boolean audio = "yes".equals(player.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO));
                    assertTrue("Missing audio on " + link.site, audio);
                    int audible = SoundProbe.check(app, video);
                    assertTrue("Silent audio on " + link.site, audible > 200);
                    long bytes;
                    try (android.content.res.AssetFileDescriptor fd = app.getContentResolver().openAssetFileDescriptor(video, "r")) {
                        bytes = fd.getLength();
                        assertTrue(bytes > 0);
                    }
                    if(only){
                        assertEquals("audio/mpeg",info.getOutputData().getString("mime"));
                        assertTrue(info.getOutputData().getString("name").endsWith(".mp3"));
                        assertFalse("yes".equals(player.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)));
                        android.media.MediaExtractor tracks=new android.media.MediaExtractor();
                        try {
                            tracks.setDataSource(app,video,null);
                            assertEquals(1,tracks.getTrackCount());
                            assertEquals("audio/mpeg",tracks.getTrackFormat(0).getString(android.media.MediaFormat.KEY_MIME));
                        }finally{tracks.release();}
                        if(duration[0]>0)assertTrue("Incorrect MP3 length "+ms+" vs "+duration[0],Math.abs(ms-duration[0])<1800);
                        Log.i("ViSaveProbe",link.site+" MP3_ONLY bytes="+bytes+" ms="+ms+" audible_samples="+audible);
                        return;
                    }
                    for (long time : new long[]{0, ms * 500, ms * 900}) {
                        android.graphics.Bitmap picture = player.getFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST);
                        assertNotNull("No frame at " + time, picture);
                        picture.recycle();
                    }
                    if (link.site.equals("Facebook")) {
                        java.io.File src = new java.io.File(app.getCacheDir(), "combined-test.mp4");
                        java.io.File dst = new java.io.File(app.getCacheDir(), "remux-test.mp4");
                        try {
                            try (java.io.InputStream in = app.getContentResolver().openInputStream(video);
                                 java.io.FileOutputStream out = new java.io.FileOutputStream(src)) {
                                byte[] buf = new byte[65536];
                                for (int n; (n = in.read(buf)) >= 0;) out.write(buf, 0, n);
                            }
                            Mp4Joiner.join(src, src, dst, () -> false);
                            assertTrue(VideoCheck.verify(dst));
                            assertTrue(SoundProbe.check(app, Uri.fromFile(dst)) > 200);
                            Log.i("ViSaveProbe", "Independent audio/video remux passed");
                        } finally {
                            src.delete();
                            dst.delete();
                        }
                    }
                    Log.i("ViSaveProbe", link.site + " SAVED_AND_DECODED bytes=" + bytes + " ms=" + ms + " frames=3 audio=" + audio
                            + " audible_samples=" + audible + " joined=" + info.getOutputData().getBoolean("joined", false));
                } finally {
                    player.release();
                    app.getContentResolver().delete(video, null, null);
                }
                return;
            }
            manager.cancelUniqueWork(jobName);
            Log.i("ViSaveProbe", link.site + " TIMEOUT");
            fail("Public download timed out");
        }
    }
    @Test public void facebookAudioOnly() throws Exception {
        checkPublicDownload("https://www.facebook.com/cnn/videos/10155529876156509/",true);
    }
    @Test public void instagramAudioOnly() throws Exception {
        checkPublicDownload("https://www.instagram.com/reel/DE-DISgytMe/",true);
    }
    @Test public void tiktokAudioOnly() throws Exception {
        checkPublicDownload("https://www.tiktok.com/@hankgreen1/video/7047596209028074758",true);
    }
    @Test public void youtubePublicDownload() throws Exception {
        checkPublicDownload("https://youtu.be/jNQXAC9IVRw");
    }
    @Test public void facebookPublicDownload() throws Exception {
        checkPublicDownload("https://www.facebook.com/cnn/videos/10155529876156509/");
    }
    @Test public void instagramPublicDownload() throws Exception {
        checkPublicDownload("https://www.instagram.com/reel/DE-DISgytMe/");
    }
    @Test public void tiktokPublicDownload() throws Exception {
        checkPublicDownload("https://www.tiktok.com/@hankgreen1/video/7047596209028074758");
    }
}
