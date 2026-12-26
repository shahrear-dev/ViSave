package dev.shahrear.visave;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;

@RunWith(AndroidJUnit4.class)
public class ScreenTest {
    static void capture(String title) throws Exception {
        Thread.sleep(600);
        android.app.Instrumentation ins=InstrumentationRegistry.getInstrumentation();
        Bitmap screen=ins.getUiAutomation().takeScreenshot();
        if(screen==null)return;
        try(FileOutputStream out=ins.getTargetContext().openFileOutput(title+".png",0)){
            screen.compress(Bitmap.CompressFormat.PNG,100,out);
        }
    }
    @Test public void switchTheme() throws Exception{
        try(ActivityScenario<SettingsActivity> screen=ActivityScenario.launch(SettingsActivity.class)){
            int[] buttons={R.id.dark,R.id.light,R.id.automatic};
            int[] modes={2,1,-1};
            for(int i=0;i<buttons.length;i++){
                int index=i;
                screen.onActivity(a->a.findViewById(buttons[index]).performClick());
                Thread.sleep(600);
                screen.onActivity(a->{
                    assertEquals(modes[index],a.getSharedPreferences("appearance",0).getInt("mode",0));
                    assertTrue(((RadioButton)a.findViewById(buttons[index])).isChecked());
                });
            }
        }
    }
    @Test public void navigationAndQueue() throws Exception{
        try(ActivityScenario<DashboardActivity> screen=ActivityScenario.launch(DashboardActivity.class)){
            Thread.sleep(1400);
            screen.onActivity(a->{
                for(int id:DashboardActivity.IDS){
                    a.findViewById(id).performClick();
                    assertTrue(a.findViewById(id).isSelected());
                    assertTrue(a.scroll.getBottom()<=a.findViewById(R.id.visave_developer_credit).getTop());
                }
                a.show(0);
                a.input.setText("bad input");
                a.analyze.performClick();
                assertEquals(a.getString(R.string.bad_link),a.feedback.getText().toString());
                a.input.setText("");a.model.message.setValue(0);
            });
            capture("home");
            screen.onActivity(a->a.findViewById(R.id.sample).performClick());
            Steps.analyze(screen,"Direct",R.id.queue_add);
            capture("queue");
            screen.recreate();
            Thread.sleep(1000);
            screen.onActivity(a->{
                assertEquals(2,a.model.page);
                assertEquals(1,a.data.queue.size());
                assertEquals(0,a.data.active);
                Entry e=a.data.queue.get(0);
                a.model.ledger.cancel(e.id);
            });
            Thread.sleep(700);
            screen.onActivity(a->assertTrue(a.data.queue.isEmpty()));
        }
    }
}
