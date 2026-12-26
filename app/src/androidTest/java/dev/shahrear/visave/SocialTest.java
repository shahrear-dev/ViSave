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

    // Independent public-page diagnostics. Only request metadata, never download these videos.
    @Test public void publicLinkDiagnostics() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        SocialDownload.initialize(app);
        for (String url : new String[]{"https://youtu.be/jNQXAC9IVRw",
                "https://www.facebook.com/cnn/videos/10155529876156509/",
                "https://www.instagram.com/reel/Chunk8-jurw/",
                "https://www.tiktok.com/@leenabhushan/video/6748451240264420610"}) {
            ShareLink link = ShareLink.parse(url);
            try {
                YoutubeDLRequest request = new YoutubeDLRequest(link.url).addOption("--simulate")
                        .addOption("--no-playlist").addOption("--socket-timeout", 8)
                        .addOption("--extractor-retries", 0).addOption("--retries", 0)
                        .addOption("--print", "%(extractor_key)s %(format_id)s");
                String output = YoutubeDL.INSTANCE.execute(request, null, null).getOut();
                Log.i("ViSaveProbe", link.site + " metadata: " + output.trim());
            } catch (Exception e) {
                String reason = String.valueOf(e.getMessage()).replaceAll("https?://[^\\s]+", "[URL]");
                Log.i("ViSaveProbe", link.site + " unavailable: " + reason.substring(Math.max(0,reason.length()-350)).replace("\n"," "));
            }
        }
    }
}
