package dev.shahrear.visave;

import static org.junit.Assert.*;
import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(AndroidJUnit4.class)
public class DownloadTest {
    @Test public void saveAndReadPublicSample() throws Exception {
        Context app = ApplicationProvider.getApplicationContext();
        DownloadManager manager = app.getSystemService(DownloadManager.class);
        try (ActivityScenario<DashboardActivity> scenario = ActivityScenario.launch(DashboardActivity.class)) {
            scenario.onActivity(a -> {
                a.findViewById(R.id.sample).performClick();

            });
            Steps.analyze(scenario,"Direct",R.id.download);
            long deadline = SystemClock.elapsedRealtime() + 70000;
            AtomicReference<String> feedback = new AtomicReference<>("");
            while (SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(1000);
                scenario.onActivity(a -> feedback.set(((TextView)a.feedback).getText().toString()));
                try (Cursor c = manager.query(new DownloadManager.Query())) {
                    if (!c.moveToFirst()) continue;
                    Downloads.Item item = new Downloads.Item(c);
                    if (item.active()) continue;
                    assertEquals("DownloadManager reason " + item.reason, DownloadManager.STATUS_SUCCESSFUL, item.state);
                    assertTrue(item.bytes > 1000000);
                    assertTrue(c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI)).contains("/ViSave/flower-"));
                    Uri video = manager.getUriForDownloadedFile(item.id);
                    MediaMetadataRetriever player = new MediaMetadataRetriever();
                    try {
                        player.setDataSource(app, video);
                        assertEquals("yes", player.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO));
                        assertNotNull(player.getFrameAtTime(0));
                    } finally {
                        player.release();
                    }
                    scenario.recreate();
                    Thread.sleep(1500);
                    scenario.onActivity(a->{a.show(0);a.findViewById(R.id.view_all).performClick();});
                    scenario.onActivity(a -> assertEquals(a.getString(R.string.open_video),
                            ((TextView)a.findViewById(R.id.action)).getText().toString()));
                    scenario.onActivity(a->a.findViewById(R.id.library).performClick());
                    Thread.sleep(650);
                    scenario.onActivity(a->{
                        Entry card=a.data.files.stream().filter(e->e.dm==item.id).findFirst().get();
                        android.view.View tile=a.pages.findViewWithTag("video:"+card.id);
                        assertNotNull(tile);
                        assertTrue("Library card should be visible",tile.getGlobalVisibleRect(new android.graphics.Rect()));
                        assertTrue(tile.getHeight()>a.u.dp(96));
                        android.widget.EditText search=a.findViewById(R.id.search);
                        search.setText("flower");
                        assertTrue(a.data.files.stream().anyMatch(e->e.dm==item.id && e.available));
                        Entry savedVideo=a.data.files.stream().filter(e->e.dm==item.id).findFirst().get();
                        a.library.toggle(savedVideo);
                        assertEquals(1,a.library.selected.size());
                        androidx.appcompat.app.AlertDialog dialog=a.library.confirm(java.util.Collections.singletonList(savedVideo));
                        assertTrue(dialog.isShowing());
                        assertEquals("Delete",dialog.getButton(-1).getText().toString());
                        dialog.getButton(-2).performClick();
                        a.library.clear();
                        a.findViewById(R.id.history).performClick();
                        assertTrue(a.data.attempts.stream().anyMatch(e->e.dm==item.id && e.state(Entry.DONE)));
                    });
                    return;
                }
            }
            fail("Download timed out. Last message was " + feedback.get());
        }
    }
}
