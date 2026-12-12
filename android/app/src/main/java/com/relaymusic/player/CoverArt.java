package com.relaymusic.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
    private final ExecutorService worker=new ThreadPoolExecutor(3,3,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(48),new ThreadPoolExecutor.DiscardOldestPolicy());
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(8*1024*1024){@Override protected int sizeOf(String key,Bitmap value){return value.getByteCount();}};
    private volatile boolean closed;
    CoverArt(Context context,Library library){lib=library;}
    void bind(ImageView view,String id){
        if(closed)return;if(id.equals(view.getTag()))return;view.setTag(id);Bitmap found=cache.get(id);if(found!=null){view.setImageBitmap(found);return;}view.setImageResource(R.drawable.relay_icon);if(id.isEmpty())return;
        worker.execute(()->{Bitmap art=loadFor(lib,id);if(art!=null&&!closed){cache.put(id,art);ui.post(()->{if(!closed&&id.equals(view.getTag()))view.setImageBitmap(art);});}});
    }
    static Bitmap loadFor(Library lib,String id){
        if(lib.has(id)){try{MediaMetadataRetriever m=new MediaMetadataRetriever();try{if(DeviceMusic.isDevice(id))m.setDataSource(lib.context,DeviceMusic.uri(id));else m.setDataSource(lib.audio(id).getAbsolutePath());byte[] b=m.getEmbeddedPicture();if(b!=null&&b.length<8_000_000){Bitmap result=decode(b);if(result!=null)return result;}}finally{m.release();}}catch(Exception ignored){}}
        if(!id.matches("yt-[A-Za-z0-9_-]{11}"))return null;
        HttpURLConnection c=null;
        try{c=(HttpURLConnection)new URL("https://i.ytimg.com/vi/"+id.substring(3)+"/mqdefault.jpg").openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(3500);c.setReadTimeout(4000);if(c.getResponseCode()!=200)return null;String type=c.getContentType();if(type==null||!type.startsWith("image/"))return null;try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>1_000_000)return null;out.write(b,0,n);}return decode(out.toByteArray());}}catch(Exception ignored){return null;}finally{if(c!=null)c.disconnect();}
    }
    private static Bitmap decode(byte[] b){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(b,0,b.length,o);if(o.outWidth<=0||o.outHeight<=0)return null;o.inSampleSize=Math.max(1,Integer.highestOneBit(Math.max(o.outWidth,o.outHeight)/320));o.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(b,0,b.length,o);}
    void close(){closed=true;worker.shutdownNow();ui.removeCallbacksAndMessages(null);cache.evictAll();}
}
