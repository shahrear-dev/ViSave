package dev.shahrear.visave;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.ServiceInfo;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import androidx.core.app.NotificationCompat;
import androidx.core.content.FileProvider;
import androidx.work.*;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import kotlin.Unit;

public final class SocialDownload extends Worker {
    static final String TAG = "social-video";
    private final Context app;
    private final String key;
    private volatile int previous = -1;
    private volatile okhttp3.Call directCall;
    private boolean audioOnly(){return getInputData().getBoolean("mp3",false);}
    private boolean converting;

    public SocialDownload(Context context, WorkerParameters params) {
        super(context, params);
        app = getApplicationContext();
        key = getId().toString();
    }

    static String enqueue(Context context, Entry link) throws Exception {
        OneTimeWorkRequest work = new OneTimeWorkRequest.Builder(SocialDownload.class)
                .setInputData(new Data.Builder().putString("url", link.audioOnly && !link.source.isEmpty()?link.source:link.url)
                        .putString("site", link.site).putBoolean("mp3",link.audioOnly)
                        .putBoolean("direct",!link.source.isEmpty())
                        .putString("tree",link.tree).putString("selector",link.selected().selector).build())
                .addTag(TAG).addTag("site:" + link.site).addTag("time:" + System.currentTimeMillis())
                .setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .keepResultsForAtLeast(7, TimeUnit.DAYS).build();
        WorkManager.getInstance(context).enqueueUniqueWork(TAG + (link.audioOnly?":mp3:":":") + link.url, ExistingWorkPolicy.KEEP, work).getResult().get();
        return work.getId().toString();
    }

    private ForegroundInfo foreground(String site) {
        if (Build.VERSION.SDK_INT >= 26) {
            app.getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(TAG, app.getString(R.string.social_notify), NotificationManager.IMPORTANCE_LOW));
        }
        NotificationCompat.Builder note = new NotificationCompat.Builder(app, TAG)
                .setSmallIcon(R.drawable.ic_visave).setContentTitle(audioOnly()?site+" · MP3":app.getString(R.string.social_label, site))
                .setContentText(app.getString(converting?R.string.mp3_encoding:R.string.downloads)).setOngoing(true).setOnlyAlertOnce(true)
                .setProgress(100, Math.max(0,previous), previous < 0).addAction(0, app.getString(R.string.cancel_download),
                        WorkManager.getInstance(app).createCancelPendingIntent(getId()));
        int id = 1000 + (key.hashCode() & 0xfffff);
        if (Build.VERSION.SDK_INT >= 29)
            return new ForegroundInfo(id, note.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        return new ForegroundInfo(id, note.build());
    }

    static void initialize(Context context) throws Exception {
        YoutubeDL.INSTANCE.init(context);
    }

    static YoutubeDLRequest request(String url, File dir, boolean combinedOnly) {
        return request(url, dir, combinedOnly, "");
    }

    private static YoutubeDLRequest request(String url,File dir,boolean combinedOnly,String selector) {
        // A ready-to-play MP4 avoids downloading two extra streams and copying the result.
        String combined = "b[ext=mp4][height<=?1080]/b[ext=mp4]";
        String format = combinedOnly ? "b" : combined
                + "/bv[ext=mp4][vcodec^=avc][height<=1080]+ba[ext=m4a]"
                + "/bv[ext=mp4][height<=1080]+ba[ext=m4a]/b";
        return new YoutubeDLRequest(url)
                .addOption("--ignore-config").addOption("--no-playlist")
                .addOption("--playlist-items", "1").addOption("--no-mtime")
                .addOption("--match-filter", "!is_live").addOption("--no-simulate")
                .addOption("--progress-template", "download:VS|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s")
                .addOption("--newline").addOption("--no-color")
                .addOption("--socket-timeout", 18).addOption("--retries", 2)
                .addOption("--fragment-retries", 2).addOption("--abort-on-unavailable-fragments")
                .addOption("-f", !combinedOnly && selector!=null && !selector.isEmpty() ? selector : format)
                .addOption("--no-abort-on-error").addOption("--fixup", "never")
                .addOption("-o", new File(dir, combinedOnly ? "combined.%(ext)s" : "video.%(ext)s").getAbsolutePath());
    }

    private static long number(String s) {
        try { return (long) Double.parseDouble(s.trim()); } catch(Exception ignored) {return -1;}
    }
    private long last;
    private void download(String url, File dir, boolean combinedOnly) throws Exception {
        previous = -1;
        String selector=audioOnly()?"ba[ext=m4a]/ba[ext=webm]/ba/b[ext=mp4]/b":getInputData().getString("selector");
        YoutubeDLRequest req=request(url,dir,combinedOnly,selector);
        YoutubeDL.INSTANCE.execute(req,key,(progress,eta,line)->{
            if(line==null || !line.trim().startsWith("VS|") || isStopped()) return Unit.INSTANCE;
            String[] p=line.split("[|]");
            if(p.length!=6) return Unit.INSTANCE;
            long bytes=number(p[1]),total=number(p[2]),now=android.os.SystemClock.elapsedRealtime();
            boolean estimate=total<=0;
            if(estimate) total=number(p[3]);
            if(now-last<600 && bytes!=total) return Unit.INSTANCE;
            previous=total>0 && bytes>=0 ? (int)Math.min(100,bytes*100/total) : -1;
            last=now;
            setProgressAsync(new Data.Builder().putInt("percent",previous).putLong("bytes",bytes)
                    .putLong("total",total).putLong("speed",number(p[4])).putLong("eta",number(p[5]))
                    .putBoolean("estimate",estimate).build());
            setForegroundAsync(foreground(getInputData().getString("site")));
            return Unit.INSTANCE;
        });
    }

    private void direct(String url,File file) throws IOException {
        okhttp3.Request request=new okhttp3.Request.Builder().url(VideoSource.parse(url))
                .header("User-Agent",VideoSource.AGENT).build();
        directCall=VideoSource.CLIENT.newBuilder().callTimeout(0,TimeUnit.SECONDS)
                .readTimeout(30,TimeUnit.SECONDS).build().newCall(request);
        try(okhttp3.Response response=directCall.execute()){
            if(!response.isSuccessful() || response.body()==null)throw new IOException("HTTP error "+response.code());
            long total=response.body().contentLength(), count=0, started=android.os.SystemClock.elapsedRealtime();
            try(InputStream in=response.body().byteStream(); OutputStream out=new FileOutputStream(file)){
                byte[] buffer=new byte[65536];
                int n;
                while((n=in.read(buffer))!=-1){
                    if(isStopped())throw new InterruptedIOException();
                    out.write(buffer,0,n);count+=n;
                    long now=android.os.SystemClock.elapsedRealtime();
                    if(now-last<600)continue;
                    last=now;
                    previous=total>0?(int)Math.min(100,count*100/total):-1;
                    long speed=now>started?count*1000/(now-started):-1;
                    setProgressAsync(new Data.Builder().putInt("percent",previous).putLong("bytes",count)
                            .putLong("total",total).putLong("speed",speed)
                            .putLong("eta",speed>0 && total>0?(total-count)/speed:-1).build());
                    setForegroundAsync(foreground(getInputData().getString("site")));
                }
            }
        }finally{directCall=null;}
    }

    private Result saveMp3(File dir,String site) throws Exception {
        File[] sources=dir.listFiles((parent,name)->name.matches("video[.](m4a|mp4|webm|mkv|mov|m4v|3gp|mp3|ogg|opus|aac|wav|flac|ts)"));
        if(sources==null || sources.length!=1)return failure("audio");
        File audio=new File(dir,"audio.mp3");
        converting=true;
        last=0;
        try{
            Mp3Encoder.convert(sources[0],audio,percent->{
                if(isStopped())throw new InterruptedIOException();
                long now=android.os.SystemClock.elapsedRealtime();
                if(now-last<600)return;
                last=now;previous=percent;
                setProgressAsync(new Data.Builder().putBoolean("encoding",true).putInt("percent",percent).build());
                setForegroundAsync(foreground(site));
            });
        }catch(Mp3Encoder.MissingAudio ex){return failure("audio");}
        catch(LinkageError ex){return failure("engine");}
        if(isStopped())return Result.failure();
        sources[0].delete();
        try{return save(audio,site,"audio/mpeg",false);}
        catch(Exception ex){return failure("storage");}
    }

    private Result save(File file,String site,String mime,boolean joined) throws IOException {
        setProgressAsync(new Data.Builder().putInt("percent",101).build());
        String ext=file.getName().substring(file.getName().lastIndexOf('.')+1);
        String name=site+"-"+System.currentTimeMillis()+"-"+key.substring(0,4)+"."+ext;
        String tree=getInputData().getString("tree");
        Uri uri=tree==null || tree.isEmpty()?publish(file,name,mime)
                :Folder.save(app,tree,name,mime,file,this::isStopped);
        return Result.success(new Data.Builder().putString("uri",uri.toString())
                .putString("name",name).putString("mime",mime).putBoolean("joined",joined).build());
    }

    private Result failure(String message) {
        return Result.failure(new Data.Builder().putString("error", message)
                .putString("url", getInputData().getString("url")).build());
    }

    @Override public Result doWork() {
        String site = getInputData().getString("site");
        String url = getInputData().getString("url");
        File dir = new File(app.getCacheDir(), "video-" + key);
        String phase = "engine";
        try {
            try {
                setForegroundAsync(foreground(site)).get(12, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException ignored) {
                // Android may restrict foreground starts after the device reconnects.
            }
            boolean direct=getInputData().getBoolean("direct",false);
            if(!direct)initialize(app);
            if (isStopped()) return Result.failure();
            if (!dir.isDirectory() && !dir.mkdirs()) return failure("storage");
            phase = "fetch";
            if(direct)direct(url,new File(dir,"video.mp4"));
            else download(url,dir,false);
            if (isStopped()) return Result.failure();
            if(audioOnly()){phase="mp3";return saveMp3(dir,site);}
            File[] videos = dir.listFiles((parent, name) -> name.matches("video[.](mp4|webm|mkv|mov|m4v|3gp)"));
            File file;
            boolean joined = false;
            if (videos != null && videos.length == 1) {
                file = videos[0];
            } else {
                File[] pictures = dir.listFiles((d, name) -> name.matches("video[.]f.+[.]mp4"));
                File[] sounds = dir.listFiles((d, name) -> name.matches("video[.]f.+[.]m4a"));
                if (pictures == null || pictures.length != 1) return failure("fetch");
                if (sounds == null || sounds.length != 1) return failure("audio");
                phase = "join";
                setProgressAsync(new Data.Builder().putInt("percent", 102).build());
                file = new File(dir, "video.mp4");
                try {
                    Mp4Joiner.join(pictures[0], sounds[0], file, this::isStopped);
                    if (!VideoCheck.verify(file)) throw new IOException("Silent mux result");
                    joined = true;
                } catch (IOException | RuntimeException e) {
                    if (isStopped()) return Result.failure();
                    String pick=getInputData().getString("selector");
                    if(pick!=null && !pick.isEmpty()) return failure("join");
                    android.util.Log.w("ViSaveProbe", "Native join failed: " + e.getClass().getSimpleName()
                            + " at " + e.getStackTrace()[0] + " " + e.getMessage());
                    // Some device extractors reject fragmented MP4. Use the server's
                    // progressive rendition only after a local mux error.
                    file.delete();
                    pictures[0].delete();
                    sounds[0].delete();
                    download(url, dir, true);
                    File[] combined = dir.listFiles((d, name) ->
                            name.matches("combined[.](mp4|webm|mkv|mov|m4v|3gp)"));
                    if (combined == null || combined.length != 1) return failure("join");
                    file = combined[0];
                }
            }
            if (isStopped()) return Result.failure();
            phase = "decode";
            if (!joined && !VideoCheck.verify(file)) return failure("audio");
            phase = "storage";
            String ext = file.getName().substring(file.getName().lastIndexOf('.') + 1);
            String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime == null || !mime.startsWith("video/")) mime = "video/" + ext;
            return save(file,site,mime,joined);
        } catch (Exception e) {
            return failure(classify(String.valueOf(e.getMessage()), phase));
        } finally {
            File[] parts = dir.listFiles();
            if (parts != null) for (File part : parts) part.delete();
            dir.delete();
        }
    }

    static String classify(String error, String phase) {
        String cause = error.toLowerCase(Locale.ROOT);
        if (cause.contains("no space left")) return "storage";
        if (cause.contains("ip address is blocked") || cause.contains("blocked ip")) return "ip";
        if (cause.contains("not a bot") || cause.contains("captcha") || cause.contains("confirm your identity"))
            return "verification";
        if (cause.contains("login required") || cause.contains("sign in") || cause.contains("private video"))
            return "login";
        if (cause.contains("too many requests") || cause.contains("http error 429")) return "limit";
        if (cause.contains("requested format is not available")) return "format";
        if (cause.matches("(?s).*(timed out|network is unreachable|name resolution|unable to resolve).*"))
            return "network";
        if (cause.matches("(?s).*(login|private|forbidden|denied|not available in|http error 403|restricted|blocked).*"))
            return "blocked";
        return phase;
    }

    private Uri publish(File file, String name, String mime) throws IOException {
        if (Build.VERSION.SDK_INT < 29) {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "ViSave");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
            File destination = new File(dir, name);
            try {
                copy(file, new FileOutputStream(destination));
                Uri uri = FileProvider.getUriForFile(app, app.getPackageName() + ".saved", destination);
                MediaScannerConnection.scanFile(app, new String[]{destination.getAbsolutePath()}, new String[]{mime}, null);
                return uri;
            } catch (IOException | RuntimeException e) {
                destination.delete();
                throw e;
            }
        }
        ContentResolver resolver = app.getContentResolver();
        ContentValues row = new ContentValues();
        row.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        row.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        row.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ViSave");
        row.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, row);
        if (uri == null) throw new IOException();
        try {
            copy(file, resolver.openOutputStream(uri));
            row.clear();
            row.put(MediaStore.MediaColumns.IS_PENDING, 0);
            if (resolver.update(uri, row, null, null) != 1) throw new IOException();
            return uri;
        } catch (IOException | RuntimeException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
    }

    private void copy(File file, OutputStream stream) throws IOException {
        if (stream == null) throw new IOException();
        try (OutputStream out = stream; FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[65536];
            int count;
            while ((count = in.read(buffer)) != -1) {
                if (isStopped()) throw new InterruptedIOException();
                out.write(buffer, 0, count);
            }
        }
    }

    @Override public void onStopped() {
        super.onStopped();
        okhttp3.Call call=directCall;
        if(call!=null)call.cancel();
        if(!getInputData().getBoolean("direct",false))YoutubeDL.INSTANCE.destroyProcessById(key);
    }
}
