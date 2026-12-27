package dev.shahrear.visave;

import android.app.UiAutomation;
import android.net.Uri;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.concurrent.atomic.AtomicReference;

public class FolderTest {
    private boolean click(String label)throws Exception{
        UiAutomation ui=InstrumentationRegistry.getInstrumentation().getUiAutomation();
        long until=SystemClock.elapsedRealtime()+5500;
        while(SystemClock.elapsedRealtime()<until){
            Thread.sleep(250);
            AccessibilityNodeInfo root=ui.getRootInActiveWindow();
            if(root==null)continue;
            for(AccessibilityNodeInfo button:root.findAccessibilityNodeInfosByText(label)){
                if(label.equalsIgnoreCase(String.valueOf(button.getText())) && button.isEnabled() &&
                        button.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;
            }
        }
        return false;
    }
    @Test public void customFolderQueueAndHistory() throws Exception{
        try(ActivityScenario<DashboardActivity> screen=ActivityScenario.launch(DashboardActivity.class)){
            screen.onActivity(a->a.findViewById(R.id.sample).performClick());
            Steps.analyze(screen,"Direct",R.id.storage);
            ScreenTest.capture("detail");
            screen.onActivity(a->a.findViewById(R.id.audio_only).performClick());
            ScreenTest.capture("mp3");
            screen.onActivity(a->{
                a.findViewById(R.id.full_video).performClick();
                assertFalse(a.model.detail.getValue().audioOnly);
            });
            screen.onActivity(a->a.folder.launch(Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADocuments%2FViSaveTest")));
            boolean picked=click("Use this folder") && click("Allow");
            if(!picked)android.util.Log.i("ViSaveProbe","Picker unavailable on this device");
            org.junit.Assume.assumeTrue("System picker did not offer folder access",picked);
            Thread.sleep(700);
            AtomicReference<String> id=new AtomicReference<>();
            screen.onActivity(a->{
                Entry e=a.model.detail.getValue();
                assertEquals("primary:Documents/ViSaveTest",android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(e.tree)));
                id.set(e.id);
                a.findViewById(R.id.queue_add).performClick();
            });
            Thread.sleep(800);
            screen.onActivity(a->a.findViewById(R.id.queue_switch).performClick());
            long until=SystemClock.elapsedRealtime()+55000;
            AtomicReference<Entry> result=new AtomicReference<>();
            while(result.get()==null && SystemClock.elapsedRealtime()<until){
                Thread.sleep(700);
                screen.onActivity(a->{
                    for(Entry e:a.data.attempts)if(id.get().equals(e.id) && !e.state(Entry.ACTIVE))result.set(e);
                });
            }
            Entry e=result.get();
            assertNotNull(e);assertEquals(e.error,Entry.DONE,e.status);
            assertTrue(e.available && e.size>1000000 && e.uri.contains("ViSaveTest"));
            screen.onActivity(a->{
                a.show(3);
                a.library.confirm(java.util.Collections.singletonList(e)).getButton(-1).performClick();
            });
            Thread.sleep(900);
            screen.onActivity(a->{
                assertFalse(a.data.files.stream().anyMatch(v->v.id.equals(e.id)));
                assertTrue(a.data.attempts.stream().anyMatch(v->v.id.equals(e.id)));
            });
            android.util.Log.i("ViSaveProbe","SAF queue, save, delete and history passed");
        }
    }
}
