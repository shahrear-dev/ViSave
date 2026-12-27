package dev.shahrear.visave;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import androidx.test.core.app.ApplicationProvider;
import java.io.File;
import org.junit.Test;

public class UpdateTest {
    @Test public void permissionAndInstallerIntents() throws Exception {
        Context app=ApplicationProvider.getApplicationContext();
        if(Build.VERSION.SDK_INT>=26){
            Intent settings=UpdateInstaller.permission(app);
            assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,settings.getAction());
            assertEquals("package:"+app.getPackageName(),settings.getDataString());
            assertEquals(app.getPackageManager().canRequestPackageInstalls(),UpdateInstaller.permitted(app));
        }
        File dir=new File(app.getCacheDir(),"updates");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Intent install=UpdateInstaller.view(app,new File(dir,"example.apk"));
        assertEquals(Intent.ACTION_VIEW,install.getAction());
        assertEquals("content",install.getData().getScheme());
        assertEquals(app.getPackageName()+".saved",install.getData().getAuthority());
        assertEquals("application/vnd.android.package-archive",install.getType());
        assertTrue((install.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
        assertEquals(0,install.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
    }
}
