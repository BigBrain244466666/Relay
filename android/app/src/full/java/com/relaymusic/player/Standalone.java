package com.relaymusic.player;
import android.content.Context;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import org.json.*;
import java.io.IOException;
import java.net.URI;
import java.util.*;
/** Full-only local engine. No Relay server, cookies, proxy service or account required. */
final class Standalone {
 private static final Object LOCK=new Object();
 private static YoutubeDLRequest request(String target){return new YoutubeDLRequest(target).addOption("--ignore-config").addOption("--socket-timeout",15).addOption("--retries",1).addOption("--extractor-retries",1).addOption("--no-warnings");}
 private static JSONObject execute(Context c,YoutubeDLRequest r)throws Exception{synchronized(LOCK){YoutubeDL engine=YoutubeDL.getInstance();engine.init(c.getApplicationContext());String result=engine.execute(r,UUID.randomUUID().toString()).getOut();return new JSONObject(result.trim());}}
 static JSONArray search(Context c,String q)throws Exception{
  if(q==null||q.trim().isEmpty()||q.length()>200)throw new IOException("Enter a search of 1–200 characters");
  JSONObject response=execute(c,request("ytsearch20:"+q).addOption("--flat-playlist").addOption("--dump-single-json").addOption("--skip-download"));
  JSONArray entries=response.optJSONArray("entries"),out=new JSONArray();Set<String> seen=new HashSet<>();if(entries==null)return out;
  for(int i=0;i<entries.length();i++){JSONObject e=entries.optJSONObject(i);if(e==null)continue;String id=e.optString("id");if(!id.matches("[A-Za-z0-9_-]{11}")||!seen.add(id))continue;out.put(new JSONObject().put("id",id).put("youtubeId",id).put("title",e.optString("title","Untitled")).put("artist",e.optString("uploader",e.optString("channel","YouTube"))).put("duration",e.optDouble("duration",0)));}return out;
 }
 static JSONObject resolve(Context c,String id)throws Exception{
  if(!id.matches("[A-Za-z0-9_-]{11}"))throw new IOException("Invalid video ID");
  JSONObject e=execute(c,request("https://www.youtube.com/watch?v="+id).addOption("--no-playlist").addOption("--skip-download").addOption("--dump-single-json").addOption("-f","bestaudio[ext=m4a][protocol=https]/bestaudio[ext=webm][protocol=https]/bestaudio[protocol=https]"));
  String url=e.optString("url");URI u=new URI(url);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||!"none".equals(e.optString("vcodec")))throw new IOException("No compatible HTTPS audio-only stream available. Try another track or open YouTube.");
  JSONObject h=e.optJSONObject("http_headers"),safe=new JSONObject();if(h!=null){Iterator<String> it=h.keys();while(it.hasNext()){String k=it.next(),v=h.optString(k);if(Arrays.asList("user-agent","accept","accept-language","referer","origin").contains(k.toLowerCase(Locale.ROOT))&&!v.contains("\r")&&!v.contains("\n"))safe.put(k,v);}}
  return new JSONObject().put("url",url).put("headers",safe).put("duration",e.optDouble("duration",0)).put("size",e.optLong("filesize",e.optLong("filesize_approx",-1))).put("codec",e.optString("acodec")).put("kbps",e.optDouble("abr",0));
 }
 static String update(Context c)throws Exception{synchronized(LOCK){YoutubeDL e=YoutubeDL.getInstance();e.init(c.getApplicationContext());e.updateYoutubeDL(c.getApplicationContext(),YoutubeDL.UpdateChannel._STABLE);return "Media engine updated • "+e.versionName(c);}}
}
