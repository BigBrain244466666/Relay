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
 // Independent extraction processes; exclusive lock only for engine updates.
 private static final java.util.concurrent.locks.ReadWriteLock ENGINE=new java.util.concurrent.locks.ReentrantReadWriteLock(true);
 private static final java.util.concurrent.atomic.AtomicInteger ACTIVE_MEDIA=new java.util.concurrent.atomic.AtomicInteger();
 static boolean transferBusy(){return ACTIVE_MEDIA.get()>0;}
 private static final Object[] RESOLVE_LOCKS=new Object[16];
 static {for(int i=0;i<RESOLVE_LOCKS.length;i++)RESOLVE_LOCKS[i]=new Object();}
 private static final Map<String,Entry> CACHE=new LinkedHashMap<>(16,.75f,true);
 private static final class Entry {final long until;final android.net.Network network;final String json;Entry(long until,android.net.Network network,String json){this.until=until;this.network=network;this.json=json;}}
 private static android.net.Network network(Context c){return ((android.net.ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetwork();}
 private static boolean initialized=false;
 private static synchronized void initialize(YoutubeDL engine,Context c)throws Exception{if(!initialized){engine.init(c.getApplicationContext());initialized=true;}}
 static void warm(Context c)throws Exception{ENGINE.readLock().lockInterruptibly();try{initialize(YoutubeDL.getInstance(),c);}finally{ENGINE.readLock().unlock();}}
 static void invalidate(String id){synchronized(CACHE){CACHE.remove(id);}}
 private static JSONObject cached(Context c,String id)throws Exception{synchronized(CACHE){Entry e=CACHE.get(id);if(e==null)return null;if(e.until<=android.os.SystemClock.elapsedRealtime()||e.network==null||!e.network.equals(network(c))){CACHE.remove(id);return null;}return new JSONObject(e.json);}}
 private static void remember(Context c,String id,JSONObject media,android.net.Network before){if(before==null||!before.equals(network(c)))return;long ttl=300000;String query=android.net.Uri.parse(media.optString("url")).getQueryParameter("expire");if(query!=null)try{ttl=Math.min(ttl,Long.parseLong(query)*1000L-System.currentTimeMillis()-60000);}catch(NumberFormatException ignored){}if(ttl<=0)return;synchronized(CACHE){CACHE.put(id,new Entry(android.os.SystemClock.elapsedRealtime()+ttl,before,media.toString()));while(CACHE.size()>12)CACHE.remove(CACHE.keySet().iterator().next());}}

 private static YoutubeDLRequest request(Context c,String target){return new YoutubeDLRequest(target).addOption("--cache-dir",new java.io.File(c.getCacheDir(),"extractor-cache").getAbsolutePath()).addOption("--ignore-config").addOption("--socket-timeout",15).addOption("--retries",0).addOption("--extractor-retries",0).addOption("--no-warnings");}
 private static JSONObject execute(Context c,YoutubeDLRequest r)throws Exception{
    return MediaRetry.run(()->executeOnce(c,r));
 }
 private static JSONObject executeOnce(Context c,YoutubeDLRequest r)throws Exception{ENGINE.readLock().lockInterruptibly();try{YoutubeDL engine=YoutubeDL.getInstance();initialize(engine,c);String result=engine.execute(r,UUID.randomUUID().toString()).getOut();return new JSONObject(result.trim());}finally{ENGINE.readLock().unlock();}}
 private static String musicCategory(JSONObject e){JSONArray cs=e.optJSONArray("categories");if(cs!=null&&cs.length()>0){for(int i=0;i<cs.length();i++)if("Music".equalsIgnoreCase(cs.optString(i)))return "Music";return cs.optString(0);}return "";}
 private static boolean musicTrack(JSONObject e){return !e.optString("track","").isEmpty()&&!e.optString("artist","").isEmpty();}
 private static String published(JSONObject e){String raw=e.optString("upload_date",e.optString("release_date",""));try{if(raw.matches("[0-9]{8}"))return java.time.LocalDate.parse(raw,java.time.format.DateTimeFormatter.BASIC_ISO_DATE).toString();long ts=e.optLong("timestamp",e.optLong("release_timestamp",0));if(ts>0)return java.time.Instant.ofEpochSecond(ts).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString();}catch(Exception ignored){}return "";}
 static JSONArray channelLatest(Context c,String id)throws Exception{if(!id.matches("[A-Za-z0-9_-]{11}"))throw new IOException("Invalid video ID");ACTIVE_MEDIA.incrementAndGet();try{JSONObject anchor=execute(c,request(c,"https://www.youtube.com/watch?v="+id).addOption("--skip-download").addOption("--no-playlist").addOption("--dump-single-json"));String channel=anchor.optString("channel_id");if(!channel.matches("UC[A-Za-z0-9_-]{22}"))throw new IOException("Public channel unavailable");JSONObject data=execute(c,request(c,"https://www.youtube.com/channel/"+channel+"/videos").addOption("--flat-playlist").addOption("--playlist-end",24).addOption("--dump-single-json").addOption("--skip-download"));JSONArray entries=data.optJSONArray("entries"),out=new JSONArray();if(entries!=null)for(int i=0;i<entries.length();i++){JSONObject e=entries.optJSONObject(i);if(e==null)continue;String v=e.optString("id");if(!v.matches("[A-Za-z0-9_-]{11}")||e.optString("live_status").equals("is_live")||e.optString("live_status").equals("is_upcoming"))continue;out.put(new JSONObject().put("id",v).put("youtubeId",v).put("title",e.optString("title","Untitled")).put("artist",e.optString("channel",anchor.optString("channel","YouTube"))).put("duration",e.optDouble("duration",0)).put("published",published(e)).put("musicCategory",musicCategory(e)).put("musicTrack",musicTrack(e)));}return out;}finally{ACTIVE_MEDIA.decrementAndGet();}}
 static JSONArray search(Context c,String q)throws Exception{return search(c,q,60);}
 static JSONArray search(Context c,String q,int limit)throws Exception{
  if(q==null||q.trim().isEmpty()||q.length()>200)throw new IOException("Enter a search of 1–200 characters");
  JSONObject response;ACTIVE_MEDIA.incrementAndGet();try{response=execute(c,request(c,"ytsearch"+Math.max(1,Math.min(300,limit))+":"+q).addOption("--flat-playlist").addOption("--dump-single-json").addOption("--skip-download"));}finally{ACTIVE_MEDIA.decrementAndGet();}
  JSONArray entries=response.optJSONArray("entries"),out=new JSONArray();Set<String> seen=new HashSet<>();if(entries==null)return out;
  for(int i=0;i<entries.length();i++){JSONObject e=entries.optJSONObject(i);if(e==null)continue;String id=e.optString("id");if(!id.matches("[A-Za-z0-9_-]{11}")||!seen.add(id))continue;out.put(new JSONObject().put("id",id).put("youtubeId",id).put("title",e.optString("title","Untitled")).put("artist",e.optString("uploader",e.optString("channel","YouTube"))).put("duration",e.optDouble("duration",0)).put("published",published(e)).put("musicCategory",musicCategory(e)).put("musicTrack",musicTrack(e)));}return out;
 }
 static JSONObject resolve(Context c,String id)throws Exception{
  if(!id.matches("[A-Za-z0-9_-]{11}"))throw new IOException("Invalid video ID");
  synchronized(RESOLVE_LOCKS[Math.floorMod(id.hashCode(),RESOLVE_LOCKS.length)]){
  JSONObject prior=cached(c,id);if(prior!=null)return prior;ACTIVE_MEDIA.incrementAndGet();try{android.net.Network before=network(c);
  JSONObject e=execute(c,request(c,"https://www.youtube.com/watch?v="+id).addOption("--no-playlist").addOption("--skip-download").addOption("--extractor-args","youtube:skip=hls,dash").addOption("--dump-single-json").addOption("-f","bestaudio[ext=m4a][protocol=https]/bestaudio[ext=webm][protocol=https]/bestaudio[protocol=https]"));
  String url=e.optString("url");URI u=new URI(url);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||!"none".equals(e.optString("vcodec")))throw new IOException("No compatible HTTPS audio-only stream available. Try another track or open YouTube.");
  JSONObject h=e.optJSONObject("http_headers"),safe=new JSONObject();if(h!=null){Iterator<String> it=h.keys();while(it.hasNext()){String k=it.next(),v=h.optString(k);if(Arrays.asList("user-agent","accept","accept-language","referer","origin").contains(k.toLowerCase(Locale.ROOT))&&!v.contains("\r")&&!v.contains("\n"))safe.put(k,v);}}
  JSONObject media=new JSONObject().put("url",url).put("headers",safe).put("duration",e.optDouble("duration",0)).put("size",e.optLong("filesize",e.optLong("filesize_approx",-1))).put("codec",e.optString("acodec")).put("kbps",e.optDouble("abr",0));remember(c,id,media,before);return media;
  }finally{ACTIVE_MEDIA.decrementAndGet();}
  }
 }
 interface DownloadProgress {void update(float percent,long eta,String line);}
 static JSONObject download(Context c,String id,java.io.File folder,long limit,DownloadProgress progress)throws Exception{
  return MediaRetry.run(()->downloadOnce(c,id,folder,limit,progress));
 }
 private static JSONObject downloadOnce(Context c,String id,java.io.File folder,long limit,DownloadProgress progress)throws Exception{
  if(!id.matches("[A-Za-z0-9_-]{11}")||limit<=0)throw new IOException("Invalid download or insufficient storage");
  // The downloader handles provider-specific chunking, retries and complete files, unlike a single raw GET.
  ACTIVE_MEDIA.incrementAndGet();try{ENGINE.readLock().lockInterruptibly();try{
   YoutubeDL engine=YoutubeDL.getInstance();initialize(engine,c);
   YoutubeDLRequest req=request(c,"https://www.youtube.com/watch?v="+id).addOption("--no-playlist").addOption("--abort-on-unavailable-fragments").addOption("--fragment-retries",0).addOption("--buffer-size","256K").addOption("--newline").addOption("--progress").addOption("--concurrent-fragments",6).addOption("--max-filesize",Long.toString(limit)).addOption("--write-info-json").addOption("--no-simulate").addOption("--no-mtime").addOption("-f",DownloadFormat.select(c.getSharedPreferences("relay",0).getBoolean("fastDownload",false))).addOption("-o",new java.io.File(folder,"track.%(ext)s").getAbsolutePath());
   final DownloadStatus meter=new DownloadStatus();
   engine.execute(req,UUID.randomUUID().toString(),(percent,eta,line)->{if(progress!=null&&(meter.shouldReport(android.os.SystemClock.elapsedRealtime(),percent)||meter.shouldReportPhase(android.os.SystemClock.elapsedRealtime(),percent)))progress.update(percent,eta,line);return kotlin.Unit.INSTANCE;});
   java.io.File info=new java.io.File(folder,"track.info.json");if(!info.isFile()||info.length()>20_000_000L)throw new IOException("Download metadata missing or invalid");
   JSONObject meta=new JSONObject(new String(java.nio.file.Files.readAllBytes(info.toPath()),java.nio.charset.StandardCharsets.UTF_8));
   java.io.File[] files=folder.listFiles((dir,name)->name.matches("track\\.(m4a|webm|mp3|ogg|opus|aac|mp4|flac|wav|mka)"));
   if(files==null||files.length!=1)throw new IOException("No completed audio file. The track may exceed your storage limit or the transfer was interrupted.");
   OfflineValidation.size(meta.optLong("filesize",-1),files[0].length(),limit);
   return new JSONObject().put("file",files[0].getAbsolutePath()).put("duration",meta.optDouble("duration",0)).put("codec",meta.optString("acodec")).put("kbps",meta.optDouble("abr",0));
  }finally{ENGINE.readLock().unlock();}}finally{ACTIVE_MEDIA.decrementAndGet();}
 }
 private static YoutubeDLRequest captionRequest(Context c,String id,java.io.File folder,boolean fast){
  YoutubeDLRequest r=request(c,"https://www.youtube.com/watch?v="+id).addOption("--no-playlist").addOption("--skip-download").addOption("--ignore-no-formats-error").addOption("--write-subs").addOption("--write-auto-subs").addOption("--sub-langs","en").addOption("--sub-format","vtt").addOption("-o",new java.io.File(folder,"caption.%(ext)s").getAbsolutePath());
  if(fast)r.addOption("--extractor-args","youtube:skip=hls,dash");
  return r;
 }
 static String captions(Context c,String id)throws Exception{
  if(!id.matches("[A-Za-z0-9_-]{11}"))throw new IOException("Invalid video ID");
  java.io.File folder=new java.io.File(c.getCacheDir(),"captions-"+UUID.randomUUID());if(!folder.mkdir())throw new IOException("Cannot create caption cache");
  boolean locked=false;try{
   ENGINE.readLock().lockInterruptibly();locked=true;YoutubeDL engine=YoutubeDL.getInstance();initialize(engine,c);
   try{engine.execute(captionRequest(c,id,folder,true),UUID.randomUUID().toString());}catch(Exception e){if(e instanceof InterruptedException)throw e;java.io.File[] incomplete=folder.listFiles((dir,name)->name.endsWith(".vtt"));if(incomplete!=null)for(java.io.File f:incomplete)f.delete();}
   java.io.File[] files=folder.listFiles((dir,name)->name.endsWith(".vtt"));
   if(files==null||files.length==0){engine.execute(captionRequest(c,id,folder,false),UUID.randomUUID().toString());files=folder.listFiles((dir,name)->name.endsWith(".vtt"));}
   if(files==null||files.length==0)throw new OfflineCaptions.Missing("No English captions available. Generate on your PC or import lyrics.");
   if(files[0].length()>1000000)throw new IOException("Caption file too large");String raw=new String(java.nio.file.Files.readAllBytes(files[0].toPath()),java.nio.charset.StandardCharsets.UTF_8);return CaptionText.toLrc(raw);
  }finally{if(locked)ENGINE.readLock().unlock();java.io.File[] files=folder.listFiles();if(files!=null)for(java.io.File f:files)f.delete();folder.delete();}
 }
 static String update(Context c)throws Exception{ENGINE.writeLock().lockInterruptibly();try{YoutubeDL e=YoutubeDL.getInstance();initialize(e,c);synchronized(CACHE){CACHE.clear();}e.updateYoutubeDL(c.getApplicationContext(),YoutubeDL.UpdateChannel._STABLE);return "Media engine updated • "+e.versionName(c);}finally{ENGINE.writeLock().unlock();}}
}
