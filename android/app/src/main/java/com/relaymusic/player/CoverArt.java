package com.relaymusic.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;

/** Full-only thumbnail loader. Artwork does not use the pinned PC session or its credentials. */
final class CoverArt {
    private final Library lib;
    private final ExecutorService worker=new ThreadPoolExecutor(3,3,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(48),(job,pool)->{
        Runnable previous=pool.getQueue().poll();
        if(previous instanceof Request)((Request)previous).discard.run();
        if(!pool.isShutdown())pool.execute(job);
    });
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(5*1024*1024){@Override protected int sizeOf(String key,Bitmap value){return value.getByteCount();}};
    private volatile boolean closed;
    private static final Object DISK=new Object();
    private static final ExecutorService prefetcher=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(128),new ThreadPoolExecutor.DiscardOldestPolicy());
    private static final java.util.Set<String> pending=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static boolean connected(Context context){try{android.net.ConnectivityManager cm=(android.net.ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);android.net.NetworkCapabilities caps=cm.getNetworkCapabilities(cm.getActiveNetwork());return caps!=null&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)&&caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);}catch(Exception e){return false;}}
    private static File file(Library lib,String id,boolean saved){File dir=new File(saved?lib.context.getFilesDir():lib.context.getCacheDir(),"relay-artwork");return new File(dir,Library.key(id)+".jpg");}
    private static Bitmap read(File f){try{if(!f.isFile()||f.length()>1_000_000)return null;Bitmap b=decode(java.nio.file.Files.readAllBytes(f.toPath()));if(b!=null)return b;f.delete();}catch(Exception ignored){}return null;}
    private static void write(Library lib,String id,Bitmap b,boolean saved){synchronized(DISK){File target=file(lib,id,saved),tmp=null;try{if(lib.context.getFilesDir().getUsableSpace()<64*Library.MB)return;target.getParentFile().mkdirs();tmp=File.createTempFile("art-",".part",target.getParentFile());try(OutputStream out=new FileOutputStream(tmp)){if(!b.compress(Bitmap.CompressFormat.JPEG,86,out))return;}java.nio.file.Files.move(tmp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);if(saved)return;File[] all=target.getParentFile().listFiles((d,n)->n.endsWith(".jpg"));if(all!=null){long bytes=0;for(File f:all)bytes+=f.length();long limit=16_000_000;if(bytes<=limit)return;java.util.Arrays.sort(all,java.util.Comparator.comparingLong(File::lastModified));for(File f:all){if(bytes<=limit)break;if(!f.equals(target)){long len=f.length();if(f.delete())bytes-=len;}}}}catch(Exception ignored){}finally{if(tmp!=null)tmp.delete();}}}
    static void prefetch(Library lib,String id){if(!BuildConfig.FULL||id.isEmpty())return;prefetcher.execute(()->{if(!pending.add(id))return;try{if(lib.has(id))loadFor(lib,id);}finally{pending.remove(id);}});}
    static boolean hasSavedArt(Library lib,String id){return !id.isEmpty()&&file(lib,id,true).isFile();}
    static long savedStamp(Library lib,String id){return id.isEmpty()?0:Math.max(file(lib,id,true).lastModified(),file(lib,id,false).lastModified());}
    // Choose a representative saturated pixel instead of assuming the centre is colourful.
    static int trackAccent(Library lib,Bitmap b,String id){String key="palette:"+id;if(b==null&&lib.prefs.contains(key))return lib.prefs.getInt(key,0xff9cefce);int value=accent(b,id);if(b!=null&&!id.isEmpty())lib.prefs.edit().putInt(key,value).apply();return value;}
    static int accent(Bitmap b,String id){if(b==null){if(id.isEmpty())return 0xff9cefce;return Color.HSVToColor(new float[]{Math.floorMod(id.hashCode(),360),.43f,.82f});}float[] hsv=new float[3];double best=-1;int chosen=b.getPixel(b.getWidth()/2,b.getHeight()/2);for(int y=0;y<9;y++)for(int x=0;x<9;x++){int c=b.getPixel(x*(b.getWidth()-1)/8,y*(b.getHeight()-1)/8);Color.colorToHSV(c,hsv);double score=hsv[1]*Math.sqrt(hsv[2])*(hsv[2]>.18?.95:.25);if(score>best){best=score;chosen=c;}}return chosen;}

    CoverArt(Context context,Library library){lib=library;}
    private final LruCache<String,Long> retryAfter=new LruCache<>(256);
    private final ConcurrentHashMap<ImageView,String> wanted=new ConcurrentHashMap<>();
    private static final class Request implements Runnable {
        final Runnable task,discard;
        Request(Runnable task,Runnable discard){this.task=task;this.discard=discard;}
        public void run(){task.run();}
    }
    // Fast flings often recycle a row before its image can be decoded.
    // Keep hits immediate and resume only the last request for each visible row.
    private final java.util.IdentityHashMap<ImageView,String> deferred=new java.util.IdentityHashMap<>();
    private boolean flinging;
    void setFlinging(boolean active){
        if(active==flinging||closed)return;
        flinging=active;
        if(active)return;
        deferred.forEach((view,id)->{
            if(view.isAttachedToWindow()&&view.isShown()&&id.equals(view.getTag()))bind(view,id);
        });
        deferred.clear();
    }
    Bitmap preview(String id){return cache.get(id);}
    void bindRow(ImageView view,String id){
        if(closed)return;
        deferred.remove(view);
        if(!flinging||id.isEmpty()||cache.get(id)!=null){bind(view,id);return;}
        wanted.remove(view);
        if(!id.equals(view.getTag())){view.setImageResource(R.drawable.relay_icon);view.setTag(id);}
        deferred.put(view,id);
    }
    void bind(ImageView view,String id){
        if(closed)return;
        Bitmap found=cache.get(id);
        if(found!=null){wanted.remove(view);view.setTag(id);view.setImageBitmap(found);return;}
        if(id.equals(wanted.get(view)))return;
        wanted.remove(view);
        if(!id.equals(view.getTag())){view.setImageResource(R.drawable.relay_icon);view.setTag(id);}
        Long deadline=retryAfter.get(id);
        if(id.isEmpty()||(deadline!=null&&android.os.SystemClock.elapsedRealtime()<deadline))return;
        wanted.put(view,id);
        worker.execute(new Request(()->{
            if(closed||!id.equals(wanted.get(view)))return;
            Bitmap b=cache.get(id);
            if(b==null)b=loadFor(lib,id);
            if(closed)return;
            if(b!=null){
                int w=b.getWidth(),h=b.getHeight(),side=Math.min(w,h);
                if(side>160)b=android.media.ThumbnailUtils.extractThumbnail(b,160,160);
                cache.put(id,b);
            }else retryAfter.put(id,android.os.SystemClock.elapsedRealtime()+30000);
            Bitmap art=b;
            ui.post(()->{if(wanted.remove(view,id)&&!closed&&art!=null&&id.equals(view.getTag()))view.setImageBitmap(art);});
        },()->wanted.remove(view,id)));
    }
    static Bitmap cachedForNotification(Library lib,String id){if(id.isEmpty())return null;Bitmap b=read(file(lib,id,true));return b!=null?b:read(file(lib,id,false));}
    static Bitmap loadFor(Library lib,String id){
        if(id.isEmpty())return null;boolean saved=lib.has(id);Bitmap disk=read(file(lib,id,true));if(disk!=null)return disk;disk=read(file(lib,id,false));if(disk!=null){if(saved)write(lib,id,disk,true);return disk;}
        if(saved){try{MediaMetadataRetriever m=new MediaMetadataRetriever();try{if(DeviceMusic.isDevice(id))m.setDataSource(lib.context,DeviceMusic.uri(id));else m.setDataSource(lib.audio(id).getAbsolutePath());byte[] b=m.getEmbeddedPicture();if(b!=null&&b.length<8_000_000){Bitmap result=decode(b);if(result!=null){if(saved)write(lib,id,result,true);return result;}}}finally{m.release();}}catch(Exception ignored){}}
        if(!id.matches("yt-[A-Za-z0-9_-]{11}")||!connected(lib.context))return null;
        HttpURLConnection c=null;
        try{c=(HttpURLConnection)new URL("https://i.ytimg.com/vi/"+id.substring(3)+"/mqdefault.jpg").openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(3500);c.setReadTimeout(4000);if(c.getResponseCode()!=200)return null;String type=c.getContentType();if(type==null||!type.startsWith("image/"))return null;try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>1_000_000)return null;out.write(b,0,n);}Bitmap result=decode(out.toByteArray());if(result!=null)write(lib,id,result,saved);return result;}}catch(Exception ignored){return null;}finally{if(c!=null)c.disconnect();}
    }
    private static Bitmap decode(byte[] b){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(b,0,b.length,o);if(o.outWidth<=0||o.outHeight<=0)return null;o.inSampleSize=Math.max(1,Integer.highestOneBit(Math.max(o.outWidth,o.outHeight)/320));o.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(b,0,b.length,o);}
    void close(){closed=true;deferred.clear();wanted.clear();worker.shutdownNow();ui.removeCallbacksAndMessages(null);cache.evictAll();}
}
