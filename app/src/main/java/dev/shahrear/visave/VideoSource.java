package dev.shahrear.visave;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

final class VideoSource {
    static final String AGENT = "ViSave/0.7 (Android)";
    static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS).build();

    static final class Unsupported extends IOException {}
    static final class Unavailable extends IOException {}

    final String url;
    final String mime;
    final String extension;

    final long size;
    private VideoSource(Response response, String mime, String extension) {
        this.url = response.request().url().toString();
        this.size = response.body().contentLength();
        this.mime = mime;
        this.extension = extension;
    }

    static HttpUrl parse(String input) {
        HttpUrl url = HttpUrl.parse(input.trim());
        if (url == null || !url.isHttps() || !url.username().isEmpty()
                || !url.password().isEmpty()) throw new IllegalArgumentException();
        return url.newBuilder().fragment(null).build();
    }

    static VideoSource resolve(OkHttpClient client, String input) throws IOException {
        Set<String> candidates = new LinkedHashSet<>();
        VideoSource direct = inspect(client, parse(input), candidates);
        if (direct != null) return direct;
        for (String link : candidates) {
            try {
                VideoSource video = inspect(client, parse(link), null);
                if (video != null) return video;
            } catch (Unavailable | IllegalArgumentException ignored) {
                // A page can advertise multiple sources, including non-HTTPS links.
            }
        }
        throw new Unsupported();
    }

    private static VideoSource inspect(OkHttpClient client, HttpUrl url, Set<String> candidates)
            throws IOException {
        Request request = new Request.Builder().url(url).header("User-Agent", AGENT).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new Unavailable();
            HttpUrl resolved = parse(response.request().url().toString());
            String type = response.header("Content-Type", "").toLowerCase(Locale.ROOT);
            byte[] bytes = response.peekBody(32).bytes();
            // Check the container too. Many servers send an HTML error page with status 200.
            if (bytes.length >= 12 && bytes[4]=='f' && bytes[5]=='t' && bytes[6]=='y' && bytes[7]=='p') {
                String brand = new String(bytes, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
                if (type.startsWith("audio/") || type.startsWith("image/")
                        || brand.matches("M4A |M4B |avif|avis|heic|heix|mif1")) return null;
                if (brand.startsWith("3g")) return new VideoSource(response, "video/3gpp", "3gp");
                if (brand.startsWith("qt") || type.startsWith("video/quicktime"))
                    return new VideoSource(response, "video/quicktime", "mov");
                return new VideoSource(response, "video/mp4", "mp4");
            }
            if (bytes.length >= 4 && bytes[0]==0x1a && bytes[1]==0x45
                    && bytes[2]==(byte)0xdf && bytes[3]==(byte)0xa3 && !type.startsWith("audio/")) {
                if (type.contains("matroska") || resolved.encodedPath().toLowerCase(Locale.ROOT).endsWith(".mkv"))
                    return new VideoSource(response, "video/x-matroska", "mkv");
                return new VideoSource(response, "video/webm", "webm");
            }
            if (candidates != null && (type.contains("text/html") || type.contains("application/xhtml"))) {
                String html = response.peekBody(512 * 1024).string();
                for (Element el : Jsoup.parse(html, resolved.toString()).select(
                        "video[src], video source[src], meta[property=og:video], "
                        + "meta[property=og:video:url], meta[property=og:video:secure_url]")) {
                    String link = el.absUrl(el.hasAttr("src") ? "src" : "content");
                    if (!link.isEmpty() && !link.equals(resolved.toString())) candidates.add(link);
                    if (candidates.size() == 4) break;
                }
            }
            return null;
        }
    }

    String filename(long timestamp) {
        String path = HttpUrl.get(url).pathSegments().get(HttpUrl.get(url).pathSegments().size()-1);
        String name = path.replaceFirst("\\.[^.]+$", "").replaceAll("[^a-zA-Z0-9_-]+", "_");
        if (name.isEmpty() || name.length() > 48) name = "video";
        return name + "-" + timestamp + "." + extension;
    }
}
