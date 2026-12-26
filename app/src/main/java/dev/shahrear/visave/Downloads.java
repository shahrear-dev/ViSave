package dev.shahrear.visave;

import android.app.Application;
import android.app.DownloadManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Downloads extends AndroidViewModel {
    final MutableLiveData<Integer> message = new MutableLiveData<>(0);
    final MutableLiveData<List<Item>> items = new MutableLiveData<>();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final ExecutorService database = Executors.newSingleThreadExecutor();
    private final AtomicBoolean querying = new AtomicBoolean();
    private final DownloadManager manager;

    public Downloads(Application app) {
        super(app);
        manager = app.getSystemService(DownloadManager.class);
    }

    static final class Item {
        final long id, total, bytes;
        final int state, reason;
        final String title, url, mime;

        Item(Cursor c) {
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

    void start(String link, long retryId) {
        if (message.getValue() == R.string.checking) return;
        try {
            ShareLink share = ShareLink.parse(link);
            if (share != null) {
                if (share.url.length() > 2500) throw new IllegalArgumentException();
                SocialDownload.enqueue(getApplication(), share);
                message.setValue(R.string.queued);
                return;
            }
        } catch (IllegalArgumentException e) {
            message.setValue(R.string.social_not_video);
            return;
        }
        message.setValue(R.string.checking);
        network.execute(() -> {
            try {
                VideoSource source = VideoSource.resolve(VideoSource.CLIENT, link);
                String name = source.filename(System.currentTimeMillis());
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(source.url))
                        .setTitle(name).setMimeType(source.mime)
                        .addRequestHeader("User-Agent", VideoSource.AGENT)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "ViSave/" + name)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                long id = manager.enqueue(request);
                if (id < 0) throw new IllegalStateException();
                message.postValue(R.string.queued);
                if (retryId >= 0) cancel(retryId);
                else refresh();
            } catch (IllegalArgumentException e) {
                message.postValue(R.string.bad_link);
            } catch (VideoSource.Unsupported e) {
                message.postValue(R.string.not_video);
            } catch (VideoSource.Unavailable e) {
                message.postValue(R.string.unavailable);
            } catch (IOException e) {
                message.postValue(R.string.offline);
            } catch (RuntimeException e) {
                message.postValue(R.string.cannot_start);
            }
        });
    }

    void cancel(long id) {
        if (database.isShutdown()) return;
        database.execute(() -> {
            try (Cursor c = manager.query(new DownloadManager.Query().setFilterById(id))) {
                // Never remove a file that completed while the button was on screen.
                if (c != null && c.moveToFirst() && new Item(c).state != DownloadManager.STATUS_SUCCESSFUL)
                    manager.remove(id);
            } catch (RuntimeException e) {
                message.postValue(R.string.cannot_start);
            }
            refresh();
        });
    }

    void refresh() {
        if (database.isShutdown() || !querying.compareAndSet(false, true)) return;
        database.execute(() -> {
            List<Item> list = new ArrayList<>();
            int finished = 0;
            try (Cursor c = manager.query(new DownloadManager.Query())) {
                if (c != null) while (c.moveToNext()) {
                    Item item = new Item(c);
                    if (item.active() || finished++ < 12) list.add(item);
                }
                items.postValue(list);
            } catch (RuntimeException e) {
                message.postValue(R.string.cannot_start);
            } finally {
                querying.set(false);
            }
        });
    }

    @Override protected void onCleared() {
        network.shutdown();
        database.shutdown();
    }
}
