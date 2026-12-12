package com.relaymusic.player;
import android.content.Context;
import org.json.*;
import java.io.IOException;
final class Standalone {
 static void warm(Context c){}
 static void invalidate(String id){}
 static JSONArray search(Context c,String q)throws Exception{throw new IOException("Standalone search is available in Full");}
 static JSONObject resolve(Context c,String id)throws Exception{throw new IOException("Standalone playback is available in Full");}
 static String captions(Context c,String id)throws Exception{throw new IOException("Captions are available in Full");}
 static String update(Context c)throws Exception{throw new IOException("Standalone engine is available in Full");}
}
