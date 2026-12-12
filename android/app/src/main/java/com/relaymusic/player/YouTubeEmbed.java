package com.relaymusic.player;

import java.util.Collections;
import java.util.Map;
import java.util.Locale;

/** Official player URL and app identity; never resolves or downloads media. */
final class YouTubeEmbed {
    static String url(String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{11}"))
            throw new IllegalArgumentException("Invalid YouTube video ID");
        return "https://www.youtube.com/embed/" + id + "?autoplay=1&playsinline=1&controls=1&fs=0";
    }
    static Map<String,String> headers(String appId) {
        if (appId == null || !appId.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
            throw new IllegalArgumentException("Invalid application ID");
        return Collections.singletonMap("Referer", "https://" + appId.toLowerCase(Locale.ROOT) + "/");
    }
}
