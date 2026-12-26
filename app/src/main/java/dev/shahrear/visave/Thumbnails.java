package dev.shahrear.visave;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.util.*;
import android.widget.ImageView;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.concurrent.*;
import okhttp3.*;

final class Thumbnails {
    private static final ExecutorService pool=Executors.newFixedThreadPool(2);
    private static final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(8*1024*1024){
        @Override protected int sizeOf(String k,Bitmap b){return b.getByteCount();}
    };
    static void load(ImageView v,Entry e){
        String key=e.available ? e.uri : e.thumbnail.isEmpty()?e.source:e.thumbnail;
        if(key.isEmpty())return;
        v.setTag(key);
        Bitmap hit=cache.get(key);
        if(hit!=null){v.setImageBitmap(hit);return;}
        WeakReference<ImageView> ref=new WeakReference<>(v);
        Context app=v.getContext().getApplicationContext();
        pool.execute(()->{
            if(ref.get()==null)return;
            try{
                Bitmap image=cache.get(key);
                if(image==null)image=decode(app,key,e.available,!e.thumbnail.isEmpty());
                if(image==null)return;
                Bitmap result=image;
                cache.put(key,result);
                ImageView view=ref.get();
                if(view!=null)view.post(()->{if(key.equals(view.getTag()))view.setImageBitmap(result);});
            }catch(Exception ignored){}
        });
    }
    private static Bitmap decode(Context app,String key,boolean local,boolean poster)throws Exception{
        if(!local && !key.startsWith("https://"))return null;
        if(local && Build.VERSION.SDK_INT>=29){
            try{return app.getContentResolver().loadThumbnail(Uri.parse(key),new Size(480,270),null);}
            catch(Exception ignored){}
        }
        if(!local && poster){
            try(Response r=VideoSource.CLIENT.newCall(new Request.Builder().url(key).build()).execute()){
                if(!r.isSuccessful() || r.body()==null || r.body().contentLength()>4000000)return null;
                byte[] data=r.peekBody(4000000).bytes();
                BitmapFactory.Options o=new BitmapFactory.Options();
                o.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,o);
                o.inSampleSize=1;
                while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>900)o.inSampleSize*=2;
                o.inJustDecodeBounds=false;
                return BitmapFactory.decodeByteArray(data,0,data.length,o);
            }
        }
        MediaMetadataRetriever m=new MediaMetadataRetriever();
        try{
            if(local)m.setDataSource(app,Uri.parse(key));else m.setDataSource(key,Collections.emptyMap());
            int w=Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h=Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            float scale=480f/Math.max(w,h);
            if(Build.VERSION.SDK_INT>=27)return m.getScaledFrameAtTime(0,2,(int)(w*scale),(int)(h*scale));
            if(w*(long)h>4000000)return null;
            Bitmap b=m.getFrameAtTime(0);
            return b==null?null:Bitmap.createScaledBitmap(b,(int)(w*scale),(int)(h*scale),true);
        }finally{m.release();}
    }
}
