package dev.shahrear.visave;

import java.io.*;
import java.net.URI;
import java.nio.file.Files;
import static dev.shahrear.visave.UpdatePolicy.*;

public final class TestPolicy {
    interface Check { void run() throws Exception; }
    static void reject(Check c)throws Exception {
        try { c.run(); } catch(Invalid expected){ return; }
        throw new AssertionError("Unsafe input accepted");
    }
    static void check(boolean condition){if(!condition) throw new AssertionError();}
    public static void main(String[] args)throws Exception {
        String pkg="dev.shahrear.visave.preview7";
        String url=REPO+"download/visave-10/ViSave-arm64-v8a.apk";
        String sha="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
        UpdatePolicy spec=new UpdatePolicy(pkg,pkg,"arm64-v8a",10,"0.10","Test",false,url,3,sha);
        check(spec.newer(9) && !spec.newer(10) && !spec.newer(11));
        check(due(1,0) && !due(INTERVAL,1) && due(INTERVAL+1,1));
        check(allowed(URI.create(url)) && allowed(URI.create(METADATA)));
        check(allowed(URI.create("https://release-assets.githubusercontent.com/file?sig=test")));
        for(String s : new String[]{url.replace("https:", "http:"),url.replace("github.com","github.com.invalid"),
                url.replace("github.com","a@github.com"),url.replace("ViSave/","another/"),
                url+"#x",url.replace("github.com","github.com:444"),url.replace("visave-10","../visave-10")})
            check(!allowed(URI.create(s)));
        reject(()->new UpdatePolicy(pkg,pkg,"arm64-v8a",11,"0.11","T",false,url,3,sha));
        reject(()->new UpdatePolicy(pkg,pkg,"arm64-v8a",10,"0.10","T",false,url,3,"bad"));
        reject(()->new UpdatePolicy(pkg,"wrong","arm64-v8a",10,"0.10","T",false,url,3,sha));
        compatible(pkg,pkg,10,9,"0.10",spec,true,false);
        reject(()->compatible(pkg,pkg,10,9,"0.10",spec,false,false));
        reject(()->compatible(pkg,pkg,10,9,"0.10",spec,true,true));
        reject(()->compatible(pkg,pkg,10,10,"0.10",spec,true,false));
        reject(()->compatible("wrong",pkg,10,9,"0.10",spec,true,false));
        reject(()->compatible(pkg,pkg,10,9,"0.11",spec,true,false));
        File file=File.createTempFile("test-policy-",".bin");
        try {
            int[] percent={0};
            try(OutputStream out=new FileOutputStream(file)){
                spec.copy(new ByteArrayInputStream("abc".getBytes()),out,p->percent[0]=p);
            }
            check(percent[0]==100);
            spec.verify(file);
            Files.write(file.toPath(),"abd".getBytes());
            reject(()->spec.verify(file));
            for(String bad : new String[]{"ab","abcd"})
                reject(()->spec.copy(new ByteArrayInputStream(bad.getBytes()),new ByteArrayOutputStream(),p->{}));
            try {
                spec.copy(new InputStream(){
                    public int read()throws IOException {throw new java.net.SocketTimeoutException();}
                },new ByteArrayOutputStream(),p->{});
                throw new AssertionError("Offline transfer succeeded");
            }catch(java.net.SocketTimeoutException expected){}
        }finally{file.delete();}
        System.out.println("Version, time limit, URL, identity, progress, truncation, timeout and digest checks passed.");
    }
}
