package dev.shahrear.visave;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.File;
import java.util.Arrays;

final class UpdateInstaller {
    static long version(PackageInfo pkg){
        return Build.VERSION.SDK_INT>=28?pkg.getLongVersionCode():pkg.versionCode;
    }

    static boolean permitted(Context context){
        return Build.VERSION.SDK_INT<26 || context.getPackageManager().canRequestPackageInstalls();
    }

    static Intent permission(Context context){
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:"+context.getPackageName()));
    }

    static Intent view(Context context,File apk){
        Uri content=FileProvider.getUriForFile(context,context.getPackageName()+".saved",apk);
        return new Intent(Intent.ACTION_VIEW).setDataAndType(content,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info){
        if(Build.VERSION.SDK_INT<28)return info.signatures;
        return info.signingInfo==null?null:info.signingInfo.getApkContentsSigners();
    }

    @SuppressWarnings("deprecation")
    static void verify(Context app,File file,UpdatePolicy spec) throws Exception {
        spec.verify(file);
        PackageManager pm=app.getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo current=pm.getPackageInfo(app.getPackageName(),flags);
        PackageInfo next=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        UpdatePolicy.require(next!=null && next.applicationInfo!=null);
        Signature[] expected=signers(current);
        boolean match=expected!=null && expected.length>0 && Arrays.equals(expected,signers(next));
        UpdatePolicy.compatible(next.packageName,app.getPackageName(),version(next),version(current),
                next.versionName,spec,match,(next.applicationInfo.flags & ApplicationInfo.FLAG_DEBUGGABLE)!=0);
    }
}
