package dev.shahrear.visave;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.atomic.AtomicReference;

final class Steps {
    static void analyze(ActivityScenario<DashboardActivity> screen,String site,int action) throws Exception {
        Context app=InstrumentationRegistry.getInstrumentation().getTargetContext();
        if(android.os.Build.VERSION.SDK_INT>=33)
            InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(
                    app.getPackageName(),android.Manifest.permission.POST_NOTIFICATIONS);
        screen.onActivity(a->a.findViewById(R.id.analyze).performClick());
        long until=SystemClock.elapsedRealtime()+70000;
        AtomicReference<String> error=new AtomicReference<>();
        while(SystemClock.elapsedRealtime()<until){
            Thread.sleep(250);
            screen.onActivity(a->{
                View v=a.findViewById(action);
                if(v!=null){if(action!=R.id.storage)v.performClick();error.set("ok");}
                else if(a.feedback.getVisibility()==View.VISIBLE)error.set(a.feedback.getText().toString());
            });
            String msg=error.get();
            if("ok".equals(msg))return;
            if(msg!=null){
                android.util.Log.i("ViSaveProbe",site+" NO_FILE "+msg);
                if(!"Direct".equals(site))for(int reason:new int[]{R.string.social_verify,R.string.social_login,
                        R.string.social_ip,R.string.social_blocked,R.string.social_limit,R.string.social_format,
                        R.string.offline,R.string.social_failed})if(msg.equals(app.getString(reason)))
                            org.junit.Assume.assumeTrue(msg,false);
                org.junit.Assert.fail(msg);
            }
        }
        org.junit.Assert.fail("Analysis timed out");
    }
}
