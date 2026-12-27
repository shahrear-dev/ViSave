package dev.shahrear.visave;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import androidx.lifecycle.MutableLiveData;
import androidx.work.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import static dev.shahrear.visave.Entry.*;

/** Serializes queue edits and reconciles Android's transfer records off the main thread. */
final class Ledger {
    static final String KEY="transfers.v1";
    static final class Snapshot {
        final List<Entry> queue=new ArrayList<>(), attempts=new ArrayList<>(), files=new ArrayList<>();
        int active, completed;
        long storage;
        boolean running,paused;
        Snapshot(State s){
            running=s.running; paused=s.paused;
            for(Entry original:s.rows){
                Entry e=original.copy();
                if(e.state(WAIT)){queue.add(e);continue;}
                attempts.add(e);
                if(e.state(ACTIVE)) active++;
                if(e.state(DONE)){
                    completed++;
                    if(e.available){files.add(e);storage+=Math.max(0,e.size);}
                }
            }
            attempts.sort((a,b)->Long.compare(b.created,a.created));
            files.sort((a,b)->Long.compare(b.finished,a.finished));
        }
    }

    public static final class State {
        public ArrayList<Entry> rows=new ArrayList<>();
        public boolean running,paused;
        Entry find(String id){
            for(Entry e:rows) if(e.id.equals(id)) return e;
            return null;
        }
        boolean duplicate(Entry pending){
            for(Entry e:rows) if(!e.id.equals(pending.id) && (e.state(ACTIVE)||e.state(WAIT)) && e.same(pending)) return true;
            return false;
        }
        void order(){rows.sort(Comparator.comparingInt(a->a.priority));}
        boolean move(String id,String target){
            Entry from=find(id), to=find(target);
            if(from==null || to==null || !from.state(WAIT) || !to.state(WAIT) || from.priority!=to.priority) return false;
            int i=rows.indexOf(to);
            rows.remove(from);rows.add(i,from);
            return true;
        }
        Entry next(){
            int used=0;
            Entry best=null;
            if(paused) return null;
            for(Entry e:rows){
                if(e.state(ACTIVE) && ++used>=2) return null;
                if(!e.state(WAIT) || !(running||e.immediate)) continue;
                boolean busy=false;
                for(Entry other:rows) if(other.state(ACTIVE) && other.url.equals(e.url)){busy=true;break;}
                if(!busy && best==null) best=e;
            }
            return best;
        }
    }
    final MutableLiveData<Snapshot> current=new MutableLiveData<>();
    final MutableLiveData<String> warning=new MutableLiveData<>();
    final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Application app;
    private final SharedPreferences prefs;
    private final DownloadManager manager;
    private final WorkManager work;
    private State state;
    private ObjectMapper codec;
    private String saved;
    private static Ledger instance;
    static synchronized Ledger get(Application app){
        if(instance==null) instance=new Ledger(app);
        return instance;
    }
    private Ledger(Application app){
        this.app=app;
        prefs=app.getSharedPreferences("appearance",0);
        manager=app.getSystemService(DownloadManager.class);
        work=WorkManager.getInstance(app);
    }
    interface Change {void apply(State s) throws Exception;}
    void edit(Change change){io.execute(()->sync(change,false,true));}
    void refresh(){io.execute(()->sync(null,true,true));}

    void add(Entry item,boolean later){
        Entry e=item.copy();
        edit(s->{
            if(s.duplicate(e)||s.find(e.id)!=null){warning.postValue("Already queued with these options.");return;}
            e.immediate=!later;
            s.rows.add(e); s.order();
            if(s.paused && !later) warning.postValue("Queue paused. Resume it to download.");
        });
    }
    void cancel(String id){
        edit(s->{
            Entry e=s.find(id);
            if(e==null)return;
            if(e.state(WAIT)){
                s.rows.remove(e);
            }else if(e.state(ACTIVE)){
                if(e.dm>=0){
                    try(Cursor c=manager.query(new DownloadManager.Query().setFilterById(e.dm))){
                        if(c!=null && c.moveToFirst() && new Downloads.Item(c).active()){
                            manager.remove(e.dm);
                            end(e,CANCEL,"");
                        }
                    }
                }else if(e.percent<101) work.cancelWorkById(UUID.fromString(e.work)).getResult().get();
                else warning.postValue("Finishing this file. Cancellation is unavailable.");
            }
        });
    }
    void delete(Set<String> ids){
        edit(s->{
            for(String id:ids){
                Entry e=s.find(id);
                if(e==null || !e.state(DONE) || !e.available) continue;
                try{
                    Uri uri=Uri.parse(e.uri);
                    if(!e.tree.isEmpty()) e.removed=DocumentsContract.deleteDocument(app.getContentResolver(),uri);
                    else if(e.dm>=0) e.removed=manager.remove(e.dm)>0;
                    else e.removed=app.getContentResolver().delete(uri,null,null)>0;
                }catch(Exception ignored){}
                if(!e.removed) warning.postValue("Could not delete "+e.title+". Check folder access.");
                inspect(e);
            }
        });
    }
    private void persist() throws Exception{
        String text=codec.writeValueAsString(state);
        if(!text.equals(saved)){
            if(!prefs.edit().putString(KEY,text).commit()) throw new IOException();
            saved=text;
        }
    }
    boolean sync(Change change,boolean checkFiles,boolean wake){
        try {
            if(state==null){
                codec=new ObjectMapper();
                saved=prefs.getString(KEY,"{}");
                state=codec.readValue(saved,State.class);
                checkFiles=true;
            }
            reconcile(checkFiles);
            if(change!=null) change.apply(state);
            persist();
            Entry e;
            while((e=state.next())!=null){
                e.created=System.currentTimeMillis();
                e.status=ACTIVE;
                try{
                    if(e.source.isEmpty() || e.audioOnly) e.work=SocialDownload.enqueue(app,e);
                    else {
                        e.dm=Downloads.start(app,e);
                        if(e.dm<0) throw new IOException();
                    }
                }catch(Exception ex){end(e,FAIL,e.source.isEmpty()?"engine":"direct");}
                persist();
            }
            Snapshot snap=new Snapshot(state);
            if(snap.queue.isEmpty() && snap.active==0){
                state.running=state.paused=false;
                snap=new Snapshot(state);
            }
            persist();
            current.postValue(snap);
            if(wake && snap.active>0) work.enqueueUniqueWork("visave.dispatch",ExistingWorkPolicy.APPEND_OR_REPLACE,
                    new OneTimeWorkRequest.Builder(QueueWorker.class).build());
            return snap.active>0;
        }catch(Exception ex){
            android.util.Log.w("ViSave","Queue update failed: "+ex.getClass().getSimpleName());
            warning.postValue("Could not update transfers. Check storage and Android Download Manager.");
            return true;
        }
    }

    private void end(Entry e,String status,String error){
        e.status=status;
        e.error=error==null?"fetch":error;
        e.finished=System.currentTimeMillis();
        if(e.state(DONE)) inspect(e);
    }
    private static String tag(WorkInfo info,String prefix){
        for(String tag:info.getTags()) if(tag.startsWith(prefix))return tag.substring(prefix.length());
        return "";
    }
    private void reconcile(boolean checkFiles) throws Exception{
        Map<Long,Downloads.Item> files=new LinkedHashMap<>();
        try(Cursor c=manager.query(new DownloadManager.Query())){
            if(c==null)throw new IOException();
            while(c.moveToNext()){
                Downloads.Item f=new Downloads.Item(c); files.put(f.id,f);
            }
        }
        Map<String,WorkInfo> jobs=new HashMap<>();
        for(WorkInfo job:work.getWorkInfosByTag(SocialDownload.TAG).get()) jobs.put(job.getId().toString(),job);
        for(Entry e:state.rows){
            Downloads.Item f=files.remove(e.dm);
            WorkInfo job=jobs.remove(e.work);
            if(e.state(ACTIVE)){
                if(f!=null) direct(e,f);
                else if(job!=null) social(e,job);
                else end(e,FAIL,"missing");
            }else if(checkFiles && e.state(DONE)) inspect(e);
        }
        // Adopt records exposed to the original application ID by v0.5.
        for(Downloads.Item f:files.values()){
            Entry e=new Entry();
            e.dm=f.id;e.title=f.title==null?"Video":f.title;e.url=f.url==null?"":f.url;
            e.created=f.modified;e.status=ACTIVE;
            state.rows.add(e);direct(e,f);
        }
        for(WorkInfo job:jobs.values()){
            Entry e=new Entry();
            e.work=job.getId().toString();e.site=tag(job,"site:");e.title=e.site+" video";
            try{e.created=Long.parseLong(tag(job,"time:"));}catch(Exception ignored){}
            e.status=ACTIVE;state.rows.add(e);social(e,job);
            if(e.finished>0) e.finished=e.created;
        }
    }
    private void direct(Entry e,Downloads.Item f){
        if(f.mime!=null)e.mime=f.mime;
        e.waiting=f.state==DownloadManager.STATUS_PAUSED;
        long now=SystemClock.elapsedRealtime();
        if(e.lastTime>0 && now-e.lastTime>=500 && e.bytes>=0){
            e.speed=Math.max(0,(f.bytes-e.bytes)*1000/(now-e.lastTime));
            e.eta=e.speed>0 && f.total>0?(f.total-f.bytes)/e.speed:-1;
        }
        e.lastTime=now;e.bytes=f.bytes;e.total=f.total;
        e.percent=f.total>0?(int)Math.min(100,f.bytes*100/f.total):-1;
        if(f.state==DownloadManager.STATUS_FAILED){
            end(e,FAIL,f.reason==DownloadManager.ERROR_INSUFFICIENT_SPACE?"disk":
                    f.reason==DownloadManager.ERROR_HTTP_DATA_ERROR?"network":"direct");
            e.finished=f.modified;
        }else if(!f.active()){
            try{
                if(e.tree.isEmpty()){
                    Uri uri=manager.getUriForDownloadedFile(e.dm);
                    if(uri!=null) e.uri=uri.toString();
                }else{
                    File tmp=new File(app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),e.id);
                    e.uri=Folder.save(app,e.tree,e.name,e.mime,tmp,()->false).toString();
                    manager.remove(e.dm);
                }
                end(e,DONE,""); e.finished=f.modified;
            }catch(Exception ex){end(e,FAIL,"storage");}
        }
    }
    private void social(Entry e,WorkInfo job){
        Data d=job.getOutputData(), p=job.getProgress();
        e.waiting=job.getState()==WorkInfo.State.ENQUEUED;
        e.percent=p.getInt("percent",-1);
        e.encoding=p.getBoolean("encoding",false);
        e.bytes=p.getLong("bytes",-1);e.total=p.getLong("total",-1);
        e.speed=p.getLong("speed",-1);e.eta=p.getLong("eta",-1);e.estimated=p.getBoolean("estimate",false);
        if(e.url.isEmpty() && d.getString("url")!=null)e.url=d.getString("url");
        switch(job.getState()){
            case FAILED: end(e,FAIL,d.getString("error"));break;
            case CANCELLED: end(e,CANCEL,"");break;
            case SUCCEEDED:
                e.uri=d.getString("uri");e.mime=d.getString("mime");
                e.audioOnly="audio/mpeg".equals(e.mime);
                if(e.url.isEmpty() && d.getString("name")!=null)e.title=d.getString("name");
                end(e,DONE,"");break;
            default:break;
        }
    }
    private void inspect(Entry e){
        e.available=false;
        if(e.removed || e.uri==null || e.uri.isEmpty())return;
        Uri uri=Uri.parse(e.uri);
        try(android.content.res.AssetFileDescriptor fd=app.getContentResolver().openAssetFileDescriptor(uri,"r")){
            if(fd==null || fd.getLength()==0)return;
            e.available=true;e.size=fd.getLength();
            if(e.duration<=0){
                MediaMetadataRetriever m=new MediaMetadataRetriever();
                try{
                    m.setDataSource(app,uri);
                    e.duration=Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                }finally{m.release();}
            }
        }catch(Exception ignored){}
    }
}
