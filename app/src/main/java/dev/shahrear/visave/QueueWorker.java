package dev.shahrear.visave;

import android.app.Application;
import android.content.Context;
import androidx.work.*;

/** Continue dispatch while the activity is closed, including after process recreation. */
public final class QueueWorker extends Worker {
    public QueueWorker(Context app, WorkerParameters params){super(app,params);}
    @Override public Result doWork(){
        Ledger ledger=Ledger.get((Application)getApplicationContext());
        long start=android.os.SystemClock.elapsedRealtime();
        try{
            while(!isStopped() && android.os.SystemClock.elapsedRealtime()-start<480000){
                if(!ledger.io.submit(()->ledger.sync(null,false,false)).get())return Result.success();
                Thread.sleep(1100);
            }
        }catch(Exception ignored){}
        return Result.retry();
    }
}
