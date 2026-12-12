package com.relaymusic.player;
import java.util.Set;
import java.util.concurrent.*;
/** Best-effort background caption caching. Never blocks a download or overwrites user lyrics. */
final class OfflineCaptions {
    private static final Set<String> pending=ConcurrentHashMap.newKeySet();
    private static final ExecutorService worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<Runnable>(32),new ThreadPoolExecutor.AbortPolicy());
    static void schedule(Library lib,String id){
        if(!BuildConfig.FULL||!id.matches("yt-[A-Za-z0-9_-]{11}")||!CoverArt.connected(lib.context)||!lib.prefs.getString("lyrics:"+id,"").isEmpty()||System.currentTimeMillis()-lib.prefs.getLong("captionAttempt:"+id,0)<86400000L||!pending.add(id))return;
        try{worker.execute(()->{try{Thread.sleep(3000);for(int wait=0;wait<60&&Standalone.transferBusy();wait++)Thread.sleep(1000);if(Standalone.transferBusy())return;if(!lib.has(id)||!CoverArt.connected(lib.context)||!lib.prefs.getString("lyrics:"+id,"").isEmpty())return;lib.prefs.edit().putLong("captionAttempt:"+id,System.currentTimeMillis()).apply();String value=Standalone.captions(lib.context,id.substring(3));if(value!=null&&!value.isEmpty()&&value.length()<=100000&&lib.prefs.getString("lyrics:"+id,"").isEmpty())lib.prefs.edit().putString("lyrics:"+id,value).apply();}catch(Exception ignored){}finally{pending.remove(id);}});}catch(RejectedExecutionException e){pending.remove(id);}
    }
}
