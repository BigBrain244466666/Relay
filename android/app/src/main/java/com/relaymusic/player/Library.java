package com.relaymusic.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import org.json.*;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/** Private files, one metadata record per track. The cap is in decimal MB. */
final class Library {
    static final long MB=1_000_000L;
    static final Object LOCK=new Object();
    final Context context; final File folder; final SharedPreferences prefs;
    Library(Context c){context=c.getApplicationContext();folder=new File(context.getFilesDir(),"audio");folder.mkdirs();prefs=context.getSharedPreferences("relay",0);}
    static String key(String id){try{byte[] b=MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte x:b){int n=x&255;s.append("0123456789abcdef".charAt(n>>>4)).append("0123456789abcdef".charAt(n&15));}return s.toString();}catch(Exception e){throw new IllegalStateException(e);}}
    File audio(String id){return new File(folder,key(id)+".audio");}
    File temp(){try{return File.createTempFile("incoming-",".part",folder);}catch(IOException e){throw new IllegalStateException(e);}}
    long budget(){return prefs.getInt("budget",250)*MB;}
    // Leave breathing room for Android and other apps, even during a staged transfer.
    void checkFree(long additional)throws IOException{long free=folder.getUsableSpace();if(free<64*MB+Math.max(0,additional))throw new IOException("Phone storage is low. Free up space (Relay keeps at least 64 MB free while copying).");}
    void cleanStaleParts(){File[] files=folder.listFiles();if(files!=null)for(File f:files)if((f.getName().startsWith("incoming-")||f.getName().startsWith("resume-"))&&f.getName().endsWith(".part")&&System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();}
    JSONObject metadata(){try{return new JSONObject(prefs.getString("tracks","{}"));}catch(JSONException e){return new JSONObject();}}
    JSONObject get(String id){if(BuildConfig.FULL&&DeviceMusic.isDevice(id))return DeviceMusic.get(id);synchronized(LOCK){JSONObject x=metadata().optJSONObject(id);return x==null?new JSONObject():x;}}
    ArrayList<JSONObject> saved(){synchronized(LOCK){JSONObject m=metadata();ArrayList<JSONObject> out=new ArrayList<>();Iterator<String> it=m.keys();while(it.hasNext()){String id=it.next();JSONObject t=m.optJSONObject(id);if(t!=null&&audio(id).isFile()&&audio(id).length()>0)out.add(t);}out.sort((a,b)->Long.compare(b.optLong("used"),a.optLong("used")));return out;}}
    ArrayList<JSONObject> known(){synchronized(LOCK){JSONObject m=metadata();ArrayList<JSONObject> out=new ArrayList<>();Iterator<String> it=m.keys();while(it.hasNext()){JSONObject t=m.optJSONObject(it.next());if(t!=null&&(has(t.optString("id"))||t.optString("youtubeId").matches("[A-Za-z0-9_-]{11}")))out.add(t);}out.sort((a,b)->Long.compare(b.optLong("played"),a.optLong("played")));return out;}}
    void rememberRemote(JSONObject track,String video,boolean played){synchronized(LOCK){if(!video.matches("[A-Za-z0-9_-]{11}"))return;String id="yt-"+video;try{JSONObject m=metadata(),t=m.optJSONObject(id);if(t==null)t=new JSONObject();t.put("id",id);t.put("youtubeId",video);for(String k:new String[]{"title","artist","duration"})if(track.has(k))t.put(k,track.get(k));if(played){long now=System.currentTimeMillis();t.put("played",now);t.put("playedClock",now);}m.put(id,t);prefs.edit().putString("tracks",m.toString()).apply();}catch(JSONException ignored){}}}
    long used(){synchronized(LOCK){long n=0;for(JSONObject t:saved())n+=audio(t.optString("id")).length();return n;}}
    boolean has(String id){if(BuildConfig.FULL&&DeviceMusic.isDevice(id))return DeviceMusic.uri(id)!=null;return audio(id).isFile()&&audio(id).length()>0;}
    void patch(String id,String field,Object value){synchronized(LOCK){try{JSONObject m=metadata();JSONObject t=m.optJSONObject(id);if(t==null)return;t.put(field,value);if(field.equals("position")||field.equals("favorite")||field.equals("played"))t.put(field+"Clock",System.currentTimeMillis());m.put(id,t);prefs.edit().putString("tracks",m.toString()).apply();}catch(JSONException ignored){}}}
    void remove(String id)throws IOException{synchronized(LOCK){if(id.equals(PlaybackService.currentId))throw new IOException("Stop this track before removing it.");File f=audio(id);if(f.exists()&&!f.delete())throw new IOException("Could not delete audio");}}
    // New tracks evict oldest idle tracks; bulk sync may instead refuse to evict.
    void commit(JSONObject row,File part,boolean evict)throws Exception{synchronized(LOCK){String id=row.optString("id");if(id.isEmpty())throw new IOException("Missing track ID");if(id.equals(PlaybackService.currentId)&&!PlaybackService.online&&has(id))throw new IOException("Stop the playing track before replacing it.");long size=part.length();if(size<=0||size>budget())throw new IOException("Track exceeds the storage limit");
        MediaMetadataRetriever r=new MediaMetadataRetriever();try{r.setDataSource(part.getAbsolutePath());String ms=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);String audio=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);if(ms==null||Long.parseLong(ms)<=0||!"yes".equals(audio))throw new IOException("File contains no playable audio");row.put("duration",Long.parseLong(ms)/1000.0);if(BuildConfig.FULL){int[] keys={MediaMetadataRetriever.METADATA_KEY_TITLE,MediaMetadataRetriever.METADATA_KEY_ARTIST,MediaMetadataRetriever.METADATA_KEY_ALBUM,MediaMetadataRetriever.METADATA_KEY_DATE};String[] fields={"title","artist","album","date"};for(int i=0;i<keys.length;i++){String value=r.extractMetadata(keys[i]);if(value!=null&&!value.trim().isEmpty()&&(row.optString("id").startsWith("local-")||!row.has(fields[i])))row.put(fields[i],value);}}}finally{r.release();}
        long remaining=used()-(has(id)?audio(id).length():0)+size;ArrayList<String> victims=new ArrayList<>();ArrayList<JSONObject> list=saved();Collections.reverse(list);for(JSONObject t:list){if(remaining<=budget())break;String old=t.optString("id");if(!evict||old.equals(id)||old.equals(PlaybackService.currentId))continue;victims.add(old);remaining-=audio(old).length();}if(remaining>budget())throw new IOException("Not enough space. Increase the limit or remove saved tracks.");
        JSONObject m=metadata();JSONObject old=m.optJSONObject(id);if(old!=null)for(String k:new String[]{"position","positionClock","favorite","favoriteClock","played","playedClock","folder","playlists"})if(old.has(k))row.put(k,old.get(k));row.put("used",System.currentTimeMillis());row.put("size",size);
        // The new audio has already been validated; replace before evicting old files.
        java.nio.file.Files.move(part.toPath(),audio(id).toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        for(String v:victims)remove(v);m.put(id,row);prefs.edit().putString("tracks",m.toString()).commit();}}
    void setBudget(int mb)throws Exception{synchronized(LOCK){if(mb<20||mb>5000)throw new IOException("Invalid storage limit");long limit=mb*MB;long n=used();ArrayList<JSONObject> list=saved();Collections.reverse(list);ArrayList<String> victims=new ArrayList<>();for(JSONObject t:list){if(n<=limit)break;String id=t.optString("id");if(id.equals(PlaybackService.currentId))continue;n-=audio(id).length();victims.add(id);}if(n>limit)throw new IOException("Stop the current track before lowering the storage limit.");for(String id:victims)remove(id);prefs.edit().putInt("budget",mb).commit();}}
    JSONArray syncRows(){synchronized(LOCK){JSONArray rows=new JSONArray();JSONObject m=metadata();Iterator<String> it=m.keys();while(it.hasNext()&&rows.length()<500){JSONObject t=m.optJSONObject(it.next());if(t==null||!t.optString("youtubeId").matches("[A-Za-z0-9_-]{11}"))continue;try{JSONObject row=new JSONObject(),track=new JSONObject(),clock=new JSONObject();for(String k:new String[]{"id","youtubeId","title","artist","duration"})if(t.has(k))track.put(k,t.get(k));for(String k:new String[]{"position","favorite","played"})if(t.has(k)&&t.optLong(k+"Clock")>0){row.put(k,t.get(k));clock.put(k,t.optLong(k+"Clock"));}if(clock.length()==0)continue;row.put("track",track);row.put("clock",clock);rows.put(row);}catch(JSONException ignored){}}return rows;}}
    void merge(JSONArray rows){synchronized(LOCK){JSONObject m=metadata();for(int i=0;i<rows.length();i++)try{JSONObject r=rows.getJSONObject(i),t=r.getJSONObject("track"),c=r.getJSONObject("clock");String id=t.getString("id");if(!id.matches("yt-[A-Za-z0-9_-]{11}"))continue;JSONObject old=m.optJSONObject(id);if(old==null)old=t;for(String k:new String[]{"position","favorite","played"})if(c.optLong(k)>old.optLong(k+"Clock")&&r.has(k)){old.put(k,r.get(k));old.put(k+"Clock",c.optLong(k));}m.put(id,old);}catch(JSONException ignored){}prefs.edit().putString("tracks",m.toString()).apply();}}
}
