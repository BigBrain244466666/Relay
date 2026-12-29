package com.relaymusic.player;
import java.io.*;
import java.util.Set;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Share one lookup per video between downloads, now playing and the lyrics dialog. */
final class OfflineCaptions {
    static final class Missing extends IOException { Missing(String text){super(text);} }
    private static final ConcurrentHashMap<String,FutureTask<String>> running=new ConcurrentHashMap<>();
    private static final Set<String> pending=ConcurrentHashMap.newKeySet();
    private static final ExecutorService worker=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(24),new ThreadPoolExecutor.AbortPolicy());
    static boolean missing(Library lib,String id){return lib.prefs.getLong("captionMissingUntil:"+id,0)>System.currentTimeMillis();}
    static String fetch(Library lib,String id,boolean manual)throws Exception{
        if(!id.matches("yt-[A-Za-z0-9_-]{11}"))throw new IOException("Invalid video ID");
        String key="lyrics:"+id,existing=lib.prefs.getString(key,"");
        if(!manual&&!existing.trim().isEmpty())return existing;
        if(missing(lib,id))throw new Missing("No English captions available. Generate on your PC or import lyrics.");
        FutureTask<String> task=new FutureTask<>(()->{
            try{
                String value=BuildConfig.FULL?Standalone.captions(lib.context,id.substring(3)):paired(lib,"/api/captions?video="+id.substring(3),null,false);
                if(value.isEmpty()||value.length()>100000)throw new IOException("No usable captions");
                if(lib.prefs.getString(key,"").trim().isEmpty())lib.prefs.edit().putString(key,value).putString("captionSource:"+id,"Video captions").apply();
                return value;
            }catch(Missing e){
                lib.prefs.edit().putLong("captionMissingUntil:"+id,System.currentTimeMillis()+21600000L).apply();throw e;
            }
        });
        FutureTask<String> other=running.putIfAbsent(id,task);boolean owner=other==null;
        try{if(owner)task.run();return (owner?task:other).get();}
        catch(ExecutionException e){if(e.getCause() instanceof Exception)throw (Exception)e.getCause();throw new IOException("Caption lookup failed");}
        finally{if(owner)running.remove(id,task);}
    }
    static void schedule(Library lib,String id){
        if(!BuildConfig.FULL||!id.matches("yt-[A-Za-z0-9_-]{11}")||!CoverArt.connected(lib.context)||!lib.prefs.getString("lyrics:"+id,"").isEmpty()||missing(lib,id)||!pending.add(id))return;
        try{worker.execute(()->{try{if(!lib.has(id)||Standalone.transferBusy()||!CoverArt.connected(lib.context))return;fetch(lib,id,false);}catch(Exception ignored){}finally{pending.remove(id);}});}catch(RejectedExecutionException e){pending.remove(id);}
    }
    static String generateOnPc(Library lib,String id)throws Exception{return generateOnPc(lib,id,false);}
    static String generateOnPc(Library lib,String id,boolean force)throws Exception{
        if(!id.matches("yt-[A-Za-z0-9_-]{11}"))throw new IOException("Sync a matching downloaded YouTube track to the PC first.");
        return paired(lib,"/api/generate-captions",new JSONObject().put("id",id).put("force",force),true);
    }
    private static String paired(Library lib,String path,JSONObject body,boolean speech)throws Exception{
        String cookie=lib.prefs.getString("cookie","");if(cookie.isEmpty())throw new IOException("Pair with your PC first.");
        String host=RelayRoute.resolve(lib.prefs,false);
        HttpsURLConnection c=PinnedConnection.open(host,path,lib.prefs.getString("pin",""));
        try{
            c.setRequestProperty("Cookie",cookie);c.setReadTimeout(speech?21600000:65000);
            if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("X-Relay-Library","1");byte[] bytes=body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);try(OutputStream out=c.getOutputStream()){out.write(bytes);}}
            int status=c.getResponseCode();InputStream raw=status==200?c.getInputStream():c.getErrorStream();
            if(raw==null)throw new IOException("PC caption request failed ("+status+")");
            String json;try(InputStream in=raw;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;){if(out.size()+n>(speech?6000000:2200000))throw new IOException("Caption response too large");out.write(b,0,n);}json=out.toString("UTF-8");}
            JSONObject data=new JSONObject(json);
            if(status!=200){if("no_captions".equals(data.optString("code")))throw new Missing(data.optString("error"));throw new IOException(data.optString("error","PC caption request failed"));}
            return CaptionText.toLrc(data.getString("vtt"),!speech);
        }finally{c.disconnect();}
    }
}
