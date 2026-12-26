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
    @Test public void receiveShareAndSaveSampleThroughNativeWorker() throws Exception {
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
            WorkManager manager = WorkManager.getInstance(app);
            OneTimeWorkRequest work = new OneTimeWorkRequest.Builder(SocialDownload.class)
                    .setInputData(new Data.Builder().putString("url", app.getString(R.string.sample_url))
                            .putString("site", "Sample").build()).build();
            manager.enqueue(work).getResult().get();
            long until = SystemClock.elapsedRealtime() + 75000;
            while (SystemClock.elapsedRealtime() < until) {
                WorkInfo info = manager.getWorkInfoById(work.getId()).get();
                if (!info.getState().isFinished()) { Thread.sleep(1000); continue; }
                assertEquals(info.getOutputData().getString("error"), WorkInfo.State.SUCCEEDED, info.getState());
                MediaMetadataRetriever player = new MediaMetadataRetriever();
                try {
                    player.setDataSource(app, Uri.parse(info.getOutputData().getString("uri")));
                    assertNotNull(player.getFrameAtTime(0));
                } finally { player.release(); }
                return;
            }
            fail("Native video transfer timed out");
        }
    }

    // Use the normal selector for speech clips. Discard all downloaded files on the emulator.
    private void checkPublicDownload(String url) throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        Intent intent = new Intent(app, DashboardActivity.class).setAction(Intent.ACTION_SEND)
                .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Watch " + url)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ShareLink link = ShareLink.parse(url);
        WorkManager manager = WorkManager.getInstance(app);
        try (ActivityScenario<DashboardActivity> screen = ActivityScenario.launch(intent)) {
            screen.onActivity(a -> assertEquals(link.url,
                    ((EditText)a.findViewById(R.id.video_link)).getText().toString()));
            boolean pictureOnly = link.site.equals("Facebook") || link.site.equals("Instagram");
            if (link.site.equals("TikTok")) {
                SocialDownload.initialize(app);
                YoutubeDLRequest probe = new YoutubeDLRequest(link.url)
                        .addOption("--simulate").addOption("--no-playlist")
                        .addOption("--socket-timeout", 15).addOption("--print", "%(track)s");
                try {
                    String track = YoutubeDL.INSTANCE.execute(probe, null, null).getOut().trim();
                    if (!track.toLowerCase(java.util.Locale.ROOT).startsWith("original sound")) {
                        Log.i("ViSaveProbe", "TikTok original speech not confirmed. Testing standalone video only.");
                        pictureOnly = true;
                    }
                } catch (Exception e) {
                    String type = SocialDownload.classify(String.valueOf(e.getMessage()), "fetch");
                    Log.i("ViSaveProbe", "TikTok NO_FILE " + type);
                    org.junit.Assume.assumeTrue("External service returned " + type, false);
                }
            }
            OneTimeWorkRequest job = new OneTimeWorkRequest.Builder(SocialDownload.class)
                    .setInputData(new Data.Builder().putString("site", link.site)
                            .putBoolean("pictureOnly", pictureOnly).putString("url", link.url).build())
                    .addTag(SocialDownload.TAG).addTag("site:" + link.site).build();
            manager.enqueue(job).getResult().get();
            long until = SystemClock.elapsedRealtime() + 115000;
            while (SystemClock.elapsedRealtime() < until) {
                WorkInfo info = manager.getWorkInfoById(job.getId()).get();
                if (!info.getState().isFinished()) { Thread.sleep(750); continue; }
                String error = info.getOutputData().getString("error");
                if (info.getState() != WorkInfo.State.SUCCEEDED) {
                    Log.i("ViSaveProbe", link.site + " NO_FILE " + error);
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
                    if (pictureOnly) assertFalse(audio);
                    long bytes;
                    try (android.content.res.AssetFileDescriptor fd = app.getContentResolver().openAssetFileDescriptor(video, "r")) {
                        bytes = fd.getLength();
                        assertTrue(bytes > 0);
                    }
                    for (long time : new long[]{0, ms * 500, ms * 900}) {
                        android.graphics.Bitmap picture = player.getFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST);
                        assertNotNull("No frame at " + time, picture);
                        picture.recycle();
                    }
                    Log.i("ViSaveProbe", link.site + " SAVED_AND_DECODED bytes=" + bytes + " ms=" + ms + " frames=3 audio=" + audio);
                } finally {
                    player.release();
                    app.getContentResolver().delete(video, null, null);
                }
                return;
            }
            manager.cancelWorkById(job.getId());
            Log.i("ViSaveProbe", link.site + " TIMEOUT");
            fail("Public download timed out");
        }
    }
    @Test public void youtubePublicDownload() throws Exception {
        checkPublicDownload("https://youtu.be/jNQXAC9IVRw");
    }
    @Test public void facebookPublicDownload() throws Exception {
        checkPublicDownload("https://www.facebook.com/cnn/videos/10155529876156509/");
    }
    @Test public void instagramPublicDownload() throws Exception {
        checkPublicDownload("https://www.instagram.com/reel/Chunk8-jurw/");
    }
    @Test public void tiktokPublicDownload() throws Exception {
        checkPublicDownload("https://www.tiktok.com/@hankgreen1/video/7047596209028074758");
    }
}
