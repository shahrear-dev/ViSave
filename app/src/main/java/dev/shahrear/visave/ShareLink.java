package dev.shahrear.visave;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.HttpUrl;

final class ShareLink {
    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"\\u200B]+", Pattern.CASE_INSENSITIVE);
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
                ShareLink found = parse(link.replaceFirst("[.,!।)\\]]+$", ""));
                if (found != null) return found.url;
            } catch (IllegalArgumentException ignored) { }
        }
        return first == null ? message.toString().trim() : first;
    }

    private static boolean domain(String host, String name) {
        return host.equals(name) || host.endsWith("." + name);
    }

    static ShareLink parse(String input) {
        HttpUrl u = VideoSource.parse(input);
        String host = u.host();
        String path = u.encodedPath();
        String[] parts = path.split("/");
        String site;
        if (domain(host, "youtube.com") || host.equals("youtu.be") || host.equals("www.youtu.be")) {
            String id = u.queryParameter("v");
            if (host.endsWith("youtu.be") && parts.length >= 2) id = parts[1];
            if (parts.length >= 3 && parts[1].matches("shorts|live|embed|v")) id = parts[2];
            if (id == null || !id.matches("[A-Za-z0-9_-]{11}")) throw new IllegalArgumentException();
            return new ShareLink("YouTube", "https://www.youtube.com/watch?v=" + id);
        } else if (domain(host, "facebook.com") || domain(host, "fb.watch") || domain(host, "fb.com")) {
            site = "Facebook";
            if (host.endsWith("facebook.com") && !path.matches("/(share|reels?|watch|video(s|\\.php)?|story\\.php|permalink\\.php|groups)(/.*)?|/.+/(videos|posts|reels?)/.+"))
                throw new IllegalArgumentException();
        } else if (domain(host, "instagram.com") || domain(host, "instagr.am")) {
            site = "Instagram";
            if (!path.matches("/([^/]+/)?(p|reels?|tv|share)/.+")) throw new IllegalArgumentException();
            if (!path.startsWith("/share/")) u = u.newBuilder().query(null).build();
        } else if (domain(host, "tiktok.com") || domain(host, "tiktokv.com")) {
            site = "TikTok";
            if (!host.matches("(vm|vt)\\.tiktok\\.com") && !path.matches("/(t|v|share|@[^/]+/video)/.+"))
                throw new IllegalArgumentException();
        } else return null;
        if (u.port() != 443 || parts.length < 2) throw new IllegalArgumentException();
        return new ShareLink(site, u.toString());
    }
}
