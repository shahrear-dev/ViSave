package dev.shahrear.visave;

import android.app.Application;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import java.io.*;
import java.util.concurrent.*;

/** Retain the transfer across rotation. The worker never holds an Activity. */
public final class Updates extends AndroidViewModel {
    enum Phase { IDLE, CHECKING, OFFER, DOWNLOAD, VERIFY, INSTALL, NOTICE }
    final MutableLiveData<Phase> phase=new MutableLiveData<>(Phase.IDLE);
    final MutableLiveData<Integer> percent=new MutableLiveData<>(0);
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Application app;
    private volatile ReleaseFeed active;
    private boolean manual;
    private static volatile UpdatePolicy pendingCritical;
    UpdatePolicy release;
    File apk;
    String notice;
    boolean inSettings;

    public Updates(Application app){
        super(app);
        this.app=app;
    }

    void check(boolean requested){
        if(phase.getValue()!=Phase.IDLE || inSettings)return;
        if(pendingCritical!=null && !requested){
            release=pendingCritical;
            phase.setValue(Phase.OFFER);
            return;
        }
        SharedPreferences prefs=app.getSharedPreferences("update_checks",0);
        long now=System.currentTimeMillis();
        if(!requested && !UpdatePolicy.due(now,prefs.getLong("last",0)))return;
        prefs.edit().putLong("last",now).apply();
        ReleaseFeed task=new ReleaseFeed();
        active=task;
        release=null;
        manual=requested;
        phase.setValue(Phase.CHECKING);
        io.execute(()->{
            try{
                PackageInfo installed=app.getPackageManager().getPackageInfo(app.getPackageName(),0);
                UpdatePolicy result=task.latest(app.getPackageName(),Build.SUPPORTED_ABIS);
                main.post(()->{
                    if(active!=task)return;
                    if(!result.newer(UpdateInstaller.version(installed))){
                        pendingCritical=null;
                        message(app.getString(R.string.update_current,installed.versionName),requested);
                        return;
                    }
                    release=result;
                    pendingCritical=result.critical?result:null;
                    phase.setValue(Phase.OFFER);
                });
            }catch(Exception e){
                int msg=R.string.update_failed;
                if(e instanceof ReleaseFeed.HttpError){
                    int code=((ReleaseFeed.HttpError)e).code;
                    if(code==404)msg=R.string.update_unavailable;
                    if(code==403 || code==429)msg=R.string.update_limited;
                }else if(e instanceof UpdatePolicy.Invalid || e instanceof IllegalArgumentException){
                    msg=R.string.update_invalid;
                }
                String reason=app.getString(msg);
                main.post(()->{if(active==task)message(reason,requested);});
            }
        });
    }

    boolean manual(){return manual;}

    private void message(String text,boolean visible){
        active=null;
        notice=text;
        phase.setValue(visible?Phase.NOTICE:Phase.IDLE);
    }

    void failed(int reason){ message(app.getString(reason),true); }

    void dismiss(){
        ReleaseFeed t=active;
        active=null;
        if(t!=null)t.cancel();
        phase.setValue(Phase.IDLE);
    }

    void download(){
        if(phase.getValue()!=Phase.OFFER)return;
        UpdatePolicy spec=release;
        ReleaseFeed task=new ReleaseFeed();
        active=task;
        percent.setValue(0);
        phase.setValue(Phase.DOWNLOAD);
        io.execute(()->{
            File target=null;
            boolean ready=false;
            int error=R.string.update_download_failed;
            try{
                File dir=new File(app.getCacheDir(),"updates");
                if(!dir.isDirectory() && !dir.mkdirs())throw new IOException();
                File[] old=dir.listFiles();
                if(old!=null)for(File f:old){
                    if(f.getName().startsWith("visave-") && f.lastModified()<System.currentTimeMillis()-UpdatePolicy.INTERVAL)
                        f.delete();
                }
                target=File.createTempFile("visave-",".apk",dir);
                int[] last={-1};
                task.download(spec,target,p->{
                    if(active!=task)throw new InterruptedIOException();
                    if(last[0]!=p){
                        last[0]=p;
                        main.post(()->{if(active==task)percent.setValue(p);});
                    }
                });
                if(active!=task)return;
                main.post(()->{if(active==task)phase.setValue(Phase.VERIFY);});
                error=R.string.update_rejected;
                UpdateInstaller.verify(app,target,spec);
                File verified=target;
                main.post(()->{
                    if(active!=task){verified.delete();return;}
                    apk=verified;
                    phase.setValue(Phase.INSTALL);
                });
                ready=true;
            }catch(Exception e){
                int result=e instanceof UpdatePolicy.Invalid?R.string.update_rejected:error;
                main.post(()->{if(active==task)failed(result);});
            }finally{
                if(!ready && target!=null)target.delete();
            }
        });
    }

    @Override protected void onCleared(){
        ReleaseFeed t=active;
        active=null;
        if(t!=null)t.cancel();
        io.shutdownNow();
    }
}
