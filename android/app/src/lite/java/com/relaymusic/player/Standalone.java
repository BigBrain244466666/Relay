package com.relaymusic.player;
import android.content.Context;
import org.json.*;
import java.io.IOException;
final class Standalone {
 static void warm(Context c){}
 static boolean transferBusy(){return false;}
 static void invalidate(String id){}
 static JSONArray channelLatest(Context c,String id)throws Exception{throw new IOException("Use paired PC for channel uploads");}
 static JSONArray search(Context c,String q)throws Exception{return search(c,q,60);}
 static JSONArray search(Context c,String q,int limit)throws Exception{throw new IOException("Standalone search is available in Full");}
 static JSONObject resolve(Context c,String id)throws Exception{throw new IOException("Standalone playback is available in Full");}
 interface DownloadProgress {void update(float percent,long eta,String line);}
 static JSONObject download(Context c,String id,java.io.File folder,long limit,DownloadProgress progress)throws Exception{throw new IOException("Standalone downloads are available in Full");}
 static String captions(Context c,String id)throws Exception{throw new IOException("Captions are available in Full");}
 static String update(Context c)throws Exception{throw new IOException("Standalone engine is available in Full");}
}
