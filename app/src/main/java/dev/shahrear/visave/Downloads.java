package dev.shahrear.visave;

import android.app.Application;
import android.app.DownloadManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Downloads extends AndroidViewModel {
    static final class Item {
        final long modified, id, total, bytes;
        final int state, reason;
        final String title, url, mime;

        Item(Cursor c) {
            modified=c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LAST_MODIFIED_TIMESTAMP));
            id = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID));
            total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            bytes = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            state = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
            title = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE));
            url = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_URI));
            mime = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE));
        }

        boolean active() {
            return state != DownloadManager.STATUS_SUCCESSFUL && state != DownloadManager.STATUS_FAILED;
        }
    }

    final MutableLiveData<Integer> message=new MutableLiveData<>(0);
    final MutableLiveData<Entry> detail=new MutableLiveData<>();
    final ExecutorService network=Executors.newSingleThreadExecutor();
    final Ledger ledger;
    String lastUrl="";
    int page,tab,sort;
    String search="",filter="All";
    Entry pending;
    boolean later;

    public Downloads(Application app){
        super(app);
        ledger=Ledger.get(app);
    }

    void analyze(String text){analyze(text,false);}
    void analyze(String text,boolean audioOnly){
        if(message.getValue()==R.string.checking) return;
        String link=ShareLink.fromText(text);lastUrl="";
        try { VideoSource.parse(link); }
        catch(IllegalArgumentException ex){message.setValue(R.string.bad_link);return;}
        lastUrl=link;
        message.setValue(R.string.checking);
        network.execute(()->{
            try {
                Entry video=Analyzer.read(getApplication(),link);
                video.audioOnly=audioOnly;
                message.postValue(0);
                detail.postValue(video);
            } catch(IllegalArgumentException ex){message.postValue(R.string.social_not_video);}
            catch(VideoSource.Unsupported ex){message.postValue(R.string.not_video);}
            catch(VideoSource.Unavailable ex){message.postValue(R.string.unavailable);}
            catch(IOException ex){message.postValue(R.string.offline);}
            catch(Exception ex){message.postValue(Entry.reason(SocialDownload.classify(String.valueOf(ex.getMessage()),"fetch")));}
        });
    }

    static long start(Application app,Entry e){
        DownloadManager.Request request=new DownloadManager.Request(Uri.parse(e.source))
                .setTitle(e.name).setMimeType(e.mime)
                .addRequestHeader("User-Agent",VideoSource.AGENT);
        if(e.tree.isEmpty()){
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,"ViSave/"+e.name)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        }else {
            request.setDestinationInExternalFilesDir(app,Environment.DIRECTORY_DOWNLOADS,e.id)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
        }
        return app.getSystemService(DownloadManager.class).enqueue(request);
    }
    @Override protected void onCleared(){network.shutdown();}
}
