package com.relaymusic.player;
public final class YouTubeEmbedTest {
    public static void main(String[] args) {
        String u=YouTubeEmbed.url("abcdefghijk");
        if(!u.equals("https://www.youtube.com/embed/abcdefghijk?autoplay=1&playsinline=1&controls=1&fs=0"))throw new AssertionError(u);
        if(!YouTubeEmbed.headers("com.relaymusic.player.full").get("Referer").equals("https://com.relaymusic.player.full/"))throw new AssertionError("Missing app identity");
        for(String bad:new String[]{null,"", "https://youtube.com", "abcdefghijk?x=1", "abc/defghij"}) {
            try{YouTubeEmbed.url(bad);throw new AssertionError("Accepted invalid ID");}catch(IllegalArgumentException expected){}
        }
        try{YouTubeEmbed.headers("https://evil.example");throw new AssertionError("Accepted invalid app ID");}catch(IllegalArgumentException expected){}
        System.out.println("Embedded video URL and identity: 8 assertions passed");
    }
}
