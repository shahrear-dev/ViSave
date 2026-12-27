package dev.shahrear.visave;

import java.io.*;
import java.net.URI;
import java.security.*;
import java.util.Locale;

/** Format contract shared with tools/release.py. URLs are derived, never arbitrary input. */
final class UpdatePolicy {
    static final String REPO = "https://github.com/shahrear-dev/ViSave/releases/";
    static final String METADATA = REPO + "latest/download/version.json";
    static final int MAX_METADATA = 32768;
    static final long MAX_APK = 160L * 1024 * 1024;
    static final long INTERVAL = 24L * 60 * 60 * 1000;
    final int code;
    final String version, notes, url, digest;
    final long length;
    final boolean critical;

    static final class Invalid extends IOException {}
    static void require(boolean valid) throws Invalid {
        if (!valid) throw new Invalid();
    }

    UpdatePolicy(String packageName, String installed, String abi, int code, String version,
                 String notes, boolean critical, String url, long length, String digest) throws Invalid {
        require(installed.equals(packageName) && code > 0 && version.matches("[0-9]+([.][0-9]+){1,3}"));
        require(abi.equals("arm64-v8a") || abi.equals("armeabi-v7a"));
        require(url.equals(REPO + "download/visave-" + code + "/ViSave-" + abi + ".apk"));
        require(digest.matches("[0-9a-f]{64}") && length > 0 && length <= MAX_APK);
        require(!notes.trim().isEmpty() && notes.length() <= 4096);
        this.code=code;
        this.version=version;
        this.notes=notes;
        this.critical=critical;
        this.url=url;
        this.length=length;
        this.digest=digest;
    }

    boolean newer(long installed) { return code > installed; }

    static boolean due(long now, long last) {
        return last <= 0 || now < last || now - last >= INTERVAL;
    }

    static boolean allowed(URI u) {
        if (!"https".equals(u.getScheme()) || u.getUserInfo()!=null || u.getPort()!=-1
                || u.getFragment()!=null || !u.equals(u.normalize())) return false;
        String host=u.getHost();
        if ("release-assets.githubusercontent.com".equals(host) || "objects.githubusercontent.com".equals(host))
            return true;
        return "github.com".equals(host) && (u.toString().equals(METADATA)
                || u.toString().matches("https://github[.]com/shahrear-dev/ViSave/releases/download/visave-[1-9][0-9]*/(version[.]json|ViSave-(arm64-v8a|armeabi-v7a)[.]apk)"));
    }

    static void compatible(String pkg, String installedPkg, long apkCode, long installedCode,
                           String apkName, UpdatePolicy spec, boolean sameSigner, boolean debug) throws Invalid {
        require(installedPkg.equals(pkg) && apkCode==spec.code && spec.newer(installedCode)
                && spec.version.equals(apkName) && sameSigner && !debug);
    }

    interface Progress { void accept(int percent) throws IOException; }

    void copy(InputStream in, OutputStream out, Progress progress) throws IOException {
        byte[] block=new byte[65536];
        long count=0;
        for(int n; (n=in.read(block))!=-1; ){
            count+=n;
            require(count<=length);
            out.write(block,0,n);
            progress.accept((int)(count*100/length));
        }
        require(count==length);
    }

    void verify(File apk) throws IOException {
        require(apk.isFile() && apk.length()==length);
        MessageDigest sha;
        try { sha=MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException e){ throw new AssertionError(e); }
        try (InputStream in=new BufferedInputStream(new FileInputStream(apk))) {
            byte[] bytes=new byte[65536];
            for(int n; (n=in.read(bytes))!=-1; ) sha.update(bytes,0,n);
        }
        StringBuilder hex=new StringBuilder();
        for(byte b:sha.digest()) hex.append(String.format(Locale.ROOT,"%02x", b&255));
        require(digest.contentEquals(hex));
    }
}
