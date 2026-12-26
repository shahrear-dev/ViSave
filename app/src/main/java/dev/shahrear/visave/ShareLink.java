package dev.shahrear.visave;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.HttpUrl;

final class ShareLink {
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"\\u200B]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern TIKTOK = Pattern.compile(
            "^/(?:@([\\w.-]*)/video|share/video|video|v|embed(?:/v2)?|player/v1)/(\\d+)(?:[.]html)?/?$");
    final String site;
    final String url;

    private ShareLink(String site, String url) {
        this.site = site;
        this.url = url;
    }

    static String fromText(CharSequence message) {
        Matcher matches = URL.matcher(message);
        String first = null;
        while (matches.find()) {
            String link = matches.group();
            if (first == null) first = link;
            try {
                ShareLink found = parse(link.replaceFirst("[.,!।)\\]’”。，]+$", ""));
                if (found != null) return found.url;
            } catch (IllegalArgumentException ignored) { }
        }
        return first == null ? message.toString().trim() : first;
    }

    private static boolean domain(String host, String name) {
        return host.equals(name) || host.endsWith("." + name);
    }

    private static String youtubeId(HttpUrl u) {
        if (domain(u.host(), "youtu.be")) return u.pathSegments().get(0);
        String path = u.encodedPath();
        if (path.equals("/attribution_link")) {
            String target = u.queryParameter("u");
            if (target == null || !target.startsWith("/watch?")) return null;
            HttpUrl nested = u.resolve(target);
            return nested == null ? null : nested.queryParameter("v");
        }
        if (path.matches("/(shorts|live|embed|v)/[^/]+/?")) return u.pathSegments().get(1);
        return path.matches("/watch/?") ? u.queryParameter("v") : null;
    }

    static ShareLink parse(String input) {
        HttpUrl u = VideoSource.parse(input);
        String host = u.host();
        String path = u.encodedPath();
        String site;
        if (domain(host, "youtube.com") || domain(host, "youtube-nocookie.com")
                || host.equals("youtu.be") || host.equals("www.youtu.be")) {
            String id = youtubeId(u);
            if (u.port() != 443 || id == null || !id.matches("[A-Za-z0-9_-]{11}"))
                throw new IllegalArgumentException();
            return new ShareLink("YouTube", "https://www.youtube.com/watch?v=" + id);
        } else if (domain(host, "facebook.com") || domain(host, "fb.watch") || domain(host, "fb.com")) {
            site = "Facebook";
            if (domain(host, "facebook.com") && !path.matches("/(share|reels?|watch|video(s|\\.php)?|story\\.php|permalink\\.php|groups)(/.*)?|/.+/(videos|posts|reels?)/.+"))
                throw new IllegalArgumentException();
        } else if (domain(host, "instagram.com") || domain(host, "instagr.am")) {
            site = "Instagram";
            if (!path.matches("/([^/]+/)?(p|reels?|tv|share)/.+")) throw new IllegalArgumentException();
            if (!path.startsWith("/share/")) u = u.newBuilder().host("www.instagram.com").query(null).build();
        } else if (domain(host, "tiktok.com") || domain(host, "tiktokv.com")) {
            site = "TikTok";
            if (u.port() != 443) throw new IllegalArgumentException();
            Matcher match = TIKTOK.matcher(path);
            if (match.matches()) {
                String owner = match.group(1);
                String prefix = owner == null || owner.isEmpty() ? "share" : "@" + owner;
                return new ShareLink(site, "https://www.tiktok.com/" + prefix + "/video/" + match.group(2));
            }
            if (host.matches("(vm|vt)\\.tiktok\\.com") && path.matches("/[A-Za-z0-9_-]+/?")) {
                u = u.newBuilder().query(null).build();
            } else if (path.matches("/t/[A-Za-z0-9_-]+/?")) {
                u = u.newBuilder().host("www.tiktok.com").query(null).build();
            } else throw new IllegalArgumentException();
        } else return null;
        if (u.port() != 443 || path.equals("/")) throw new IllegalArgumentException();
        return new ShareLink(site, u.toString());
    }
}
