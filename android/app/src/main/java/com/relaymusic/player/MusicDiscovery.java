package com.relaymusic.player;
import java.util.Locale;
import java.util.regex.Pattern;
/** Conservative recommendation classifier, not a restriction on manual search. */
final class MusicDiscovery {
 static final Pattern NON_MUSIC=Pattern.compile("\\b(podcast|interview|tutorial|walkthrough|gameplay|vlog|reaction|commentary|documentary|news|review|trailer|unboxing|behind the scenes|how to|highlights|explained|episode|tier list|prank|analysis|livestream|shorts|challenge|funny moments)\\b",Pattern.CASE_INSENSITIVE);
 static final Pattern MUSIC=Pattern.compile("\\b(music|song|songs|lyrics|lyric|remix|remixes|nightcore|phonk|lofi|lo-fi|instrumental|soundtrack|ost|album|beats|beat|playlist|mix|mashup|sped up|slowed|reverb|official audio|live performance|cover|karaoke|dj set|techno|electronic|jazz|hip hop|classical|rap|edm|metal|acoustic|synthwave|drum and bass)\\b",Pattern.CASE_INSENSITIVE);
 static boolean query(String q){return q!=null&&!q.trim().isEmpty()&&!NON_MUSIC.matcher(q).find();}
 static boolean accept(String title,String artist,String category,boolean track){
   String t=title==null?"":title,a=artist==null?"":artist,c=category==null?"":category.trim().toLowerCase(Locale.ROOT);
   if(NON_MUSIC.matcher(t).find())return false;
   if(!c.isEmpty()&&!c.equals("music")&&!c.equals("10"))return false;
   return track||c.equals("music")||c.equals("10")||a.toLowerCase(Locale.ROOT).endsWith(" - topic")||MUSIC.matcher(t+" "+a).find();
 }
}
