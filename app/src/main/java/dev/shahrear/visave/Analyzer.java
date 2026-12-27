package dev.shahrear.visave;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import com.yausername.youtubedl_android.*;
import org.json.*;
import java.util.*;
import okhttp3.HttpUrl;

final class Analyzer {
    static Entry read(Context app,String input) throws Exception {
        Entry e=new Entry();
        e.url=VideoSource.parse(input).toString();
        ShareLink share=ShareLink.parse(e.url);
        if(share==null){
            VideoSource video=VideoSource.resolve(VideoSource.CLIENT,e.url);
            e.source=video.url;
            e.mime=video.mime;
            e.name=video.filename(System.currentTimeMillis());
            List<String> path=HttpUrl.get(video.url).pathSegments();
            e.title=path.get(path.size()-1);
            if(e.title.isEmpty()) e.title=e.name;
            e.choices.add(new Entry.Choice("Original · "+video.extension.toUpperCase(Locale.ROOT),"",video.size));
            MediaMetadataRetriever m=new MediaMetadataRetriever();
            try {
                m.setDataSource(video.url, Collections.emptyMap());
                e.duration=Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            } catch(Exception ignored) {} finally { try{m.release();}catch(Exception ignored){} }
            return e;
        }
        if(share.url.length()>2500) throw new IllegalArgumentException();
        e.site=share.site; e.url=share.url;
        SocialDownload.initialize(app);
        YoutubeDLRequest query=new YoutubeDLRequest(e.url).addOption("--ignore-config")
                .addOption("--simulate").addOption("--no-playlist").addOption("--playlist-items","1")
                .addOption("--socket-timeout",15).addOption("--dump-single-json");
        JSONObject info=new JSONObject(YoutubeDL.INSTANCE.execute(query,e.id,null).getOut().trim());
        if(info.optJSONArray("entries")!=null) info=info.getJSONArray("entries").getJSONObject(0);
        if(info.optBoolean("is_live")) throw new Exception("Live stream");
        e.title=info.optString("title",e.site+" video");
        e.thumbnail=info.optString("thumbnail","");
        e.duration=(long)(info.optDouble("duration",-1)*1000);
        choices(e,info);
        return e;
    }
    static long size(JSONObject f){return f.optLong("filesize",f.optLong("filesize_approx",-1));}
    static void choices(Entry e,JSONObject info){
        e.choices.add(new Entry.Choice("Auto · Best compatible","",-1));
        JSONArray formats=info.optJSONArray("formats");
        if(formats==null) return;
        JSONObject audio=null;
        for(int i=0;i<formats.length();i++){
            JSONObject f=formats.optJSONObject(i);
            if(f!=null && "m4a".equals(f.optString("ext")) && "none".equals(f.optString("vcodec"))
                    && !f.optBoolean("has_drm") && f.optString("format_id").matches("[a-zA-Z0-9_.-]+")) audio=f;
        }
        Set<String> seen=new HashSet<>();
        for(int i=formats.length()-1;i>=0;i--){
            JSONObject f=formats.optJSONObject(i);
            if(f==null || f.optBoolean("has_drm") || "none".equals(f.optString("vcodec","none"))) continue;
            String ext=f.optString("ext"), id=f.optString("format_id");
            if(!ext.matches("mp4|webm|mkv|mov|m4v|3gp") || !id.matches("[a-zA-Z0-9_.-]+")) continue;
            int height=f.optInt("height");
            long n=size(f);
            if("none".equals(f.optString("acodec","none"))){
                if(audio==null || !ext.equals("mp4")) continue;
                id+="+"+audio.optString("format_id");
                n=n>0 && size(audio)>0 ? n+size(audio) : -1;
            }
            String label=(height>0?height+"p":"Original")+" · "+ext.toUpperCase(Locale.ROOT);
            if(seen.add(label)) e.choices.add(new Entry.Choice(label,id,n));
        }
        // Only quote an Auto estimate when the rendition is unambiguous.
        if(e.choices.size()==2 && formats.length()==1) e.choices.get(0).size=e.choices.get(1).size;
    }
}
