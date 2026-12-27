package dev.shahrear.visave;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import java.io.*;
import java.net.URI;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import static dev.shahrear.visave.UpdatePolicy.*;

final class ReleaseFeed {
    private static final OkHttpClient CLIENT=VideoSource.CLIENT.newBuilder()
            .followRedirects(false).followSslRedirects(false).readTimeout(25,TimeUnit.SECONDS).build();
    private volatile Call call;
    private volatile boolean cancelled;

    static final class HttpError extends IOException {
        final int code;
        HttpError(int code){ this.code=code; }
    }

    void cancel(){
        cancelled=true;
        Call c=call;
        if(c!=null)c.cancel();
    }

    private Response fetch(String url,boolean apk) throws IOException {
        URI uri=URI.create(url);
        for(int i=0;i<5;i++){
            require(allowed(uri));
            Request request=new Request.Builder().url(uri.toString())
                    .header("User-Agent","ViSave-Android").header("Accept-Encoding","identity")
                    .header("Cache-Control","no-cache").build();
            Call c=CLIENT.newCall(request);
            call=c;
            c.timeout().timeout(apk?180:12,TimeUnit.SECONDS);
            if(cancelled)throw new InterruptedIOException();
            Response response=c.execute();
            if(response.code()==200 && response.body()!=null)return response;
            try{
                String next=response.header("Location");
                if(!response.isRedirect() || next==null)throw new HttpError(response.code());
                uri=uri.resolve(next);
            }finally{response.close();}
        }
        throw new Invalid();
    }

    private static String text(JsonNode n,String key) throws Invalid {
        JsonNode value=n.path(key);
        require(value.isTextual() && !value.textValue().trim().isEmpty());
        return value.textValue();
    }

    static UpdatePolicy parse(byte[] data,String pkg,String[] supported) throws Invalid {
        require(data.length>0 && data.length<=MAX_METADATA);
        JsonNode root;
        try{
            root=new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(data);
        }catch(IOException | RuntimeException ex){throw new Invalid();}
        require(root!=null && root.isObject() && root.path("versionCode").isInt()
                && root.path("mandatory").isBoolean() && root.path("assets").isObject());
        JsonNode notes=root.path("changelog");
        require(notes.isArray() && notes.size()>0 && notes.size()<=16);
        StringBuilder summary=new StringBuilder();
        for(JsonNode line:notes){
            require(line.isTextual() && line.textValue().matches("[^\\p{Cc}\\p{Cf}]{1,300}")
                    && !line.textValue().trim().isEmpty());
            if(summary.length()>0)summary.append("\n");
            summary.append("• ").append(line.textValue());
        }
        for(String abi:supported){
            JsonNode file=root.path("assets").path(abi);
            if(file.isMissingNode())continue;
            require(file.path("bytes").isIntegralNumber() && file.path("bytes").canConvertToLong());
            return new UpdatePolicy(text(root,"applicationId"),pkg,abi,root.get("versionCode").intValue(),
                    text(root,"version"),summary.toString(),root.get("mandatory").booleanValue(),
                    text(file,"downloadUrl"),file.get("bytes").longValue(),text(file,"sha256"));
        }
        throw new Invalid();
    }

    UpdatePolicy latest(String pkg,String[] supported) throws IOException {
        try(Response r=fetch(METADATA,false)){
            require(r.body().contentLength()<=MAX_METADATA);
            return parse(r.peekBody(MAX_METADATA+1).bytes(),pkg,supported);
        }
    }

    void download(UpdatePolicy release,File apk,Progress progress) throws IOException {
        try(Response r=fetch(release.url,true);OutputStream out=new BufferedOutputStream(new FileOutputStream(apk))){
            long bytes=r.body().contentLength();
            require(bytes==-1 || bytes==release.length);
            release.copy(r.body().byteStream(),out,progress);
        }
    }
}
