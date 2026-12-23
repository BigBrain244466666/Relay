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
    static final java.util.concurrent.atomic.AtomicLong revision=new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong storageRevision=new java.util.concurrent.atomic.AtomicLong();
    static void invalidateStorage(){storageRevision.incrementAndGet();revision.incrementAndGet();}
    private long indexedStorage=-1;
    private Map<String,Long> sizes;
    static String audioName(String id){String stem=id.matches("recovered-[a-f0-9]{64}")?id.substring(10):key(id);return stem+".audio";}
    File audio(String id){return AudioVolumes.find(context,audioName(id));}
    File[] files(){return AudioVolumes.files(context);}
    File destination()throws IOException{return AudioVolumes.require(context,prefs.getString(AudioVolumes.SETTING,""));}
    File temp(){try{return File.createTempFile("incoming-",".part",destination());}catch(IOException e){throw new IllegalStateException(e);}}
    long budget(){return prefs.getInt("budget",250)*MB;}
    // Leave breathing room for Android and other apps, even during a staged transfer.
    void checkFree(long additional)throws IOException{long free=destination().getUsableSpace();if(free<64*MB+Math.max(0,additional))throw new IOException("Selected storage is low. Free up space (Relay keeps at least 64 MB free while copying).");}
    void cleanStaleParts(){File[] files=files();if(files!=null)for(File f:files){if(System.currentTimeMillis()-f.lastModified()<=86400000L)continue;if((f.getName().startsWith("incoming-")||f.getName().startsWith("resume-"))&&f.getName().endsWith(".part"))f.delete();else if(f.isDirectory()&&f.getName().startsWith("download-")){File[] parts=f.listFiles();if(parts!=null)for(File part:parts)part.delete();f.delete();}}}
    private android.util.AtomicFile indexBackup(){return new android.util.AtomicFile(new File(context.getFilesDir(),"relay-library-index.json"));}
    private JSONObject readIndexBackup(){try{return new JSONObject(new String(indexBackup().readFully(),StandardCharsets.UTF_8));}catch(Exception e){return new JSONObject();}}
    JSONObject metadata(){return readMetadata(false);}
    private JSONObject readMetadata(boolean merge){synchronized(LOCK){JSONObject m;try{m=new JSONObject(prefs.getString("tracks","{}"));}catch(Exception e){m=new JSONObject();}boolean empty=m.length()==0;if(!empty&&!merge)return m;JSONObject backup=readIndexBackup();Iterator<String> it=backup.keys();while(it.hasNext()){String id=it.next();JSONObject row=backup.optJSONObject(id);if(m.optJSONObject(id)==null&&row!=null&&(empty||audio(id).isFile()))try{m.put(id,row);}catch(JSONException ignored){}}return m;}}
    void saveMetadata(JSONObject m){synchronized(LOCK){String data=m.toString();android.util.AtomicFile backup=indexBackup();FileOutputStream out=null;try{out=backup.startWrite();out.write(data.getBytes(StandardCharsets.UTF_8));backup.finishWrite(out);out=null;}catch(IOException e){if(out!=null)backup.failWrite(out);throw new IllegalStateException("Cannot protect library index; free some storage",e);}boolean persisted=prefs.edit().putString("tracks",data).commit();revision.incrementAndGet();if(!persisted)throw new IllegalStateException("Library index saved to recovery copy; preferences write failed");}}
    void checkpoint(){synchronized(LOCK){JSONObject m=readMetadata(true);if(m.length()>0&&(!indexBackup().getBaseFile().exists()||!m.toString().equals(prefs.getString("tracks",""))))saveMetadata(m);}}
    int physicalCount(){synchronized(LOCK){File[] files=files();if(files==null)throw new IllegalStateException("Cannot read audio folder");int n=0;for(File f:files)if(f.isFile()&&f.getName().matches("[a-f0-9]{64}\\.audio")&&f.length()>0)n++;return n;}}
    int recoverOrphans()throws Exception{synchronized(LOCK){JSONObject m=metadata();Set<String> mapped=new HashSet<>();Iterator<String> ids=m.keys();while(ids.hasNext())mapped.add(audio(ids.next()).getName());File[] files=files();int n=0;if(files!=null)for(File f:files){String name=f.getName();if(!f.isFile()||!name.matches("[a-f0-9]{64}\\.audio")||f.length()==0||mapped.contains(name))continue;MediaMetadataRetriever r=new MediaMetadataRetriever();try{r.setDataSource(f.getAbsolutePath());String duration=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);if(duration==null||Long.parseLong(duration)<=0||!"yes".equals(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)))continue;String id="recovered-"+name.substring(0,64);String title=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),artist=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);JSONObject row=new JSONObject().put("id",id).put("title",title==null||title.trim().isEmpty()?"Recovered audio "+name.substring(0,8):title).put("artist",artist==null?"Unknown artist":artist).put("duration",Long.parseLong(duration)/1000.0).put("size",f.length()).put("used",f.lastModified());m.put(id,row);n++;}catch(RuntimeException ignored){}finally{try{r.release();}catch(Exception ignored){}}}if(n>0)saveMetadata(m);return n;}}

    // SharedPreferences returns the same immutable string until the index changes.
    // Never expose a mutable reference to a cached track.
    private String source;
    private JSONObject cached;
    private synchronized JSONObject readRow(String id){
        String data=prefs.getString("tracks","{}");
        if(source!=data){
            try{cached=new JSONObject(data);}catch(JSONException e){cached=new JSONObject();}
            if(cached.length()==0)cached=readIndexBackup();
            source=data;
        }
        JSONObject row=cached.optJSONObject(id);
        if(row!=null)try{return new JSONObject(row.toString());}catch(JSONException ignored){}
        return new JSONObject();
    }
    JSONObject get(String id){
        if(BuildConfig.FULL&&DeviceMusic.isDevice(id)){
            JSONObject local=DeviceMusic.get(id);
            return local.length()==0?local:LocalTrackFields.merge(local,readRow(id));
        }
        return readRow(id);
    }
    BrowseIndex browse(){
        long version=revision.get();
        // Only the activity index worker reads this cache. Metadata edits do not touch the disk listing.
        long storage=storageRevision.get();
        if(indexedStorage!=storage){
            AudioVolumes.refresh(context);
            sizes=BrowseIndex.sizes(files());
            indexedStorage=storage;
        }
        return BrowseIndex.fromSizes(version,metadata(),BuildConfig.FULL?DeviceMusic.list():Collections.emptyList(),sizes,Library::audioName);
    }
    void markPlayed(String id,long now){
        synchronized(LOCK){
            try{
                JSONObject m=metadata(),row=m.optJSONObject(id);
                if(row==null){if(!DeviceMusic.isDevice(id))return;row=new JSONObject().put("id",id);}
                row.put("used",now).put("played",now).put("playedClock",now);
                m.put(id,row);saveMetadata(m);
            }catch(JSONException ignored){}
        }
    }
    ArrayList<JSONObject> saved(){synchronized(LOCK){JSONObject m=metadata();ArrayList<JSONObject> out=new ArrayList<>();Iterator<String> it=m.keys();while(it.hasNext()){String id=it.next();JSONObject t=m.optJSONObject(id);if(t!=null&&audio(id).length()>0){try{t.put("id",id);}catch(JSONException ignored){}out.add(t);}}out.sort((a,b)->Long.compare(b.optLong("used"),a.optLong("used")));return out;}}
    ArrayList<JSONObject> known(){synchronized(LOCK){JSONObject m=metadata();ArrayList<JSONObject> out=new ArrayList<>();Iterator<String> it=m.keys();while(it.hasNext()){JSONObject t=m.optJSONObject(it.next());if(t!=null&&(has(t.optString("id"))||t.optString("youtubeId").matches("[A-Za-z0-9_-]{11}")))out.add(t);}out.removeIf(t->DeviceMusic.isDevice(t.optString("id")));if(BuildConfig.FULL)for(JSONObject local:DeviceMusic.list())out.add(get(local.optString("id")));out.sort((a,b)->Long.compare(b.optLong("played"),a.optLong("played")));return out;}}
    void rememberRemote(JSONObject track,String video,boolean played){synchronized(LOCK){if(!video.matches("[A-Za-z0-9_-]{11}"))return;String id="yt-"+video;try{JSONObject m=metadata(),t=m.optJSONObject(id);if(t==null)t=new JSONObject();t.put("id",id);t.put("youtubeId",video);for(String k:new String[]{"title","artist","duration","published","musicCategory","musicTrack"})if(track.has(k)&&(!k.equals("duration")||!has(id)))t.put(k,track.get(k));if(played){long now=System.currentTimeMillis();t.put("played",now);t.put("playedClock",now);}m.put(id,t);saveMetadata(m);}catch(JSONException ignored){}}}
    long used(){synchronized(LOCK){long n=0;File[] files=files();if(files!=null)for(File f:files)if(f.isFile()&&f.getName().matches("[a-f0-9]{64}\\.audio"))n+=f.length();return n;}}
    boolean has(String id){if(BuildConfig.FULL&&DeviceMusic.isDevice(id))return DeviceMusic.uri(id)!=null;File f=audio(id);return f.isFile()&&f.length()>0;}
    void patch(String id,String field,Object value){synchronized(LOCK){try{JSONObject m=metadata();JSONObject t=m.optJSONObject(id);if(DeviceMusic.isDevice(id)){if(!BuildConfig.FULL||!has(id)||!LocalTrackFields.allowed(field))return;if(t==null){t=new JSONObject();t.put("id",id);}}else if(t==null)return;t.put(field,value);if(field.equals("position")||field.equals("favorite")||field.equals("played"))t.put(field+"Clock",System.currentTimeMillis());m.put(id,t);if(field.equals("position"))prefs.edit().putString("tracks",m.toString()).apply();else saveMetadata(m);}catch(JSONException ignored){}}}
    int organizeSaved(List<String> ids,String field,String name)throws JSONException{synchronized(LOCK){if(!field.equals("folder")&&!field.equals("playlists"))throw new IllegalArgumentException("Invalid group field");JSONObject m=metadata();int count=0;for(String id:new LinkedHashSet<>(ids)){if(DeviceMusic.isDevice(id)||!has(id))continue;JSONObject t=m.optJSONObject(id);if(t==null)continue;t.put(field,field.equals("folder")?name:BulkGroups.addPlaylist(t.optString("playlists"),name));count++;}if(count>0)saveMetadata(m);return count;}}
    void remove(String id)throws IOException{synchronized(LOCK){if(id.equals(PlaybackService.currentId))throw new IOException("Stop this track before removing it.");File f=audio(id);if(f.exists()&&!f.delete())throw new IOException("Could not delete audio");invalidateStorage();}}
    // Saved tracks are never automatically evicted.
    void commit(JSONObject row,File part,boolean evict)throws Exception{synchronized(LOCK){String id=row.optString("id");if(id.isEmpty())throw new IOException("Missing track ID");if(id.equals(PlaybackService.currentId)&&!PlaybackService.online&&has(id))throw new IOException("Stop the playing track before replacing it.");long size=part.length();OfflineValidation.size(row.optLong("size",-1),size,budget());double expected=row.optDouble("expectedDuration",row.optDouble("duration",0));
        MediaMetadataRetriever r=new MediaMetadataRetriever();try{r.setDataSource(part.getAbsolutePath());String ms=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);String audio=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);if(ms==null||Long.parseLong(ms)<=0||!"yes".equals(audio))throw new IOException("File contains no playable audio");double actual=Long.parseLong(ms)/1000.0;OfflineValidation.duration(expected,actual);if(expected>0&&row.optString("youtubeId").matches("[A-Za-z0-9_-]{11}")){verifyTail(part,expected);row.put("expectedDuration",expected);}row.put("duration",actual);if(BuildConfig.FULL){int[] keys={MediaMetadataRetriever.METADATA_KEY_TITLE,MediaMetadataRetriever.METADATA_KEY_ARTIST,MediaMetadataRetriever.METADATA_KEY_ALBUM,MediaMetadataRetriever.METADATA_KEY_DATE};String[] fields={"title","artist","album","date"};for(int i=0;i<keys.length;i++){String value=r.extractMetadata(keys[i]);if(value!=null&&!value.trim().isEmpty()&&(row.optString("id").startsWith("local-")||!row.has(fields[i])))row.put(fields[i],value);}}}finally{r.release();}
        long remaining=used()-(has(id)?audio(id).length():0)+size;if(remaining>budget())throw new IOException("Not enough space. Increase the limit or remove saved tracks.");
        JSONObject m=metadata();JSONObject old=m.optJSONObject(id);if(old!=null)for(String k:new String[]{"position","positionClock","favorite","favoriteClock","played","playedClock","folder","playlists"})if(old.has(k))row.put(k,old.get(k));row.put("used",System.currentTimeMillis());row.put("size",size);
        // The new audio has already been validated; replace before evicting old files.
        File dir=destination(),target=audio(id);
        if(!target.exists())target=new File(dir,audioName(id));
        AudioVolumes.install(part,target);invalidateStorage();
        m.put(id,row);saveMetadata(m);}
        SharedMusic.afterSave(this,row);if(BuildConfig.FULL){CoverArt.prefetch(this,row.optString("id"));OfflineCaptions.schedule(this,row.optString("id"));}}
    // Some containers advertise the original duration even if their last bytes are missing.
    private static void verifyTail(File file,double expected)throws IOException{
        long target=(long)(Math.max(0,expected-OfflineValidation.tolerance(expected))*1_000_000);
        if(target<=0)return;
        android.media.MediaExtractor extractor=new android.media.MediaExtractor();try{
            extractor.setDataSource(file.getAbsolutePath());boolean found=false;for(int i=0;i<extractor.getTrackCount();i++){String mime=extractor.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith("audio/")){extractor.selectTrack(i);found=true;break;}}
            if(!found)throw new IOException("No audio track to validate");extractor.seekTo(target,android.media.MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            java.nio.ByteBuffer sample=java.nio.ByteBuffer.allocate(256*1024);while(extractor.getSampleTime()>=0){if(extractor.getSampleTime()>=target){if(extractor.readSampleData(sample,0)>0)return;break;}if(!extractor.advance())break;}
            throw new IOException("Audio ends before the expected song length. Download again.");
        }catch(RuntimeException e){throw new IOException("Could not verify the end of the audio",e);}finally{extractor.release();}
    }
    void setBudget(int mb)throws Exception{synchronized(LOCK){if(mb<20||mb>500000)throw new IOException("Invalid storage limit");if(!prefs.edit().putInt("budget",mb).commit())throw new IOException("Could not save storage limit");}}
    JSONArray syncRows(){synchronized(LOCK){JSONArray rows=new JSONArray();JSONObject m=metadata();Iterator<String> it=m.keys();while(it.hasNext()&&rows.length()<500){JSONObject t=m.optJSONObject(it.next());if(t==null||!t.optString("youtubeId").matches("[A-Za-z0-9_-]{11}"))continue;try{JSONObject row=new JSONObject(),track=new JSONObject(),clock=new JSONObject();for(String k:new String[]{"id","youtubeId","title","artist","duration"})if(t.has(k))track.put(k,t.get(k));for(String k:new String[]{"position","favorite","played"})if(t.has(k)&&t.optLong(k+"Clock")>0){row.put(k,t.get(k));clock.put(k,t.optLong(k+"Clock"));}if(clock.length()==0)continue;row.put("track",track);row.put("clock",clock);rows.put(row);}catch(JSONException ignored){}}return rows;}}
    void merge(JSONArray rows){synchronized(LOCK){JSONObject m=metadata();for(int i=0;i<rows.length();i++)try{JSONObject r=rows.getJSONObject(i),t=r.getJSONObject("track"),c=r.getJSONObject("clock");String id=t.getString("id");if(!id.matches("yt-[A-Za-z0-9_-]{11}"))continue;JSONObject old=m.optJSONObject(id);if(old==null)old=t;for(String k:new String[]{"position","favorite","played"})if(c.optLong(k)>old.optLong(k+"Clock")&&r.has(k)){old.put(k,r.get(k));old.put(k+"Clock",c.optLong(k));}m.put(id,old);}catch(JSONException ignored){}saveMetadata(m);}}
}
