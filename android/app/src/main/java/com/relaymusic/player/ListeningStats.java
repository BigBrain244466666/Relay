package com.relaymusic.player;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.*;

/** Device-local listening aggregates, independent of the saved music index. */
final class ListeningStats {
    private final SharedPreferences prefs;
    private JSONObject tracks,days; private String sessionId=""; private long sessionMs; private boolean counted,dirty;
    ListeningStats(Context context){prefs=context.getSharedPreferences("relay_listening_stats_v1",Context.MODE_PRIVATE);tracks=read(prefs,"tracks");days=read(prefs,"days");}
    private static JSONObject read(SharedPreferences p,String key){try{return new JSONObject(p.getString(key,"{}"));}catch(Exception e){return new JSONObject();}}
    private static String day(Date date){return new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(date);}
    void newSession(){sessionId="";sessionMs=0;counted=false;}
    void record(String id,String title,String artist,long ms){if(id==null||id.isEmpty()||ms<=0)return;try{if(!id.equals(sessionId)){newSession();sessionId=id;}JSONObject t=tracks.optJSONObject(id);if(t==null){t=new JSONObject();tracks.put(id,t);}t.put("title",title==null||title.isEmpty()?id:title);t.put("artist",artist==null?"":artist);t.put("ms",t.optLong("ms")+ms);sessionMs+=ms;if(!counted&&sessionMs>=10000){t.put("plays",t.optLong("plays")+1);counted=true;}String key=day(new Date());days.put(key,days.optLong(key)+ms);dirty=true;}catch(Exception ignored){}}
    void flush(){if(dirty){prefs.edit().putString("tracks",tracks.toString()).putString("days",days.toString()).apply();dirty=false;}}
    private static String duration(long ms){long m=ms/60000;return m>=60?(m/60)+"h "+(m%60)+"m":m>0?m+" min":(ms/1000)+" sec";}
    static String report(Context context){ListeningStats s=new ListeningStats(context);ArrayList<JSONObject> list=new ArrayList<>();long total=0,plays=0,week=0;Iterator<String> it=s.tracks.keys();while(it.hasNext()){JSONObject t=s.tracks.optJSONObject(it.next());if(t!=null){list.add(t);total+=t.optLong("ms");plays+=t.optLong("plays");}}Calendar cal=Calendar.getInstance();StringBuilder daily=new StringBuilder();for(int i=6;i>=0;i--){Calendar d=(Calendar)cal.clone();d.add(Calendar.DAY_OF_YEAR,-i);long ms=s.days.optLong(day(d.getTime()));week+=ms;daily.append(new SimpleDateFormat("EEE, MMM d",Locale.getDefault()).format(d.getTime())).append("  ·  ").append(duration(ms)).append('\n');}StringBuilder b=new StringBuilder("Today: "+duration(s.days.optLong(day(cal.getTime())))+"\nLast 7 days: "+duration(week)+"\nAll time: "+duration(total)+"\nTracks heard: "+list.size()+"\nPlays (10s+): "+plays+"\n\nDaily activity\n"+daily);list.sort((a,c)->Long.compare(c.optLong("ms"),a.optLong("ms")));b.append("\nMost listened (time)\n");appendRank(b,list,false);list.sort((a,c)->{int n=Long.compare(c.optLong("plays"),a.optLong("plays"));return n!=0?n:Long.compare(c.optLong("ms"),a.optLong("ms"));});b.append("\nMost played\n");appendRank(b,list,true);b.append("\nOn this device, from this update onward. Relay audio only; embedded videos are not counted. Pauses and seeks do not add listening time.");return b.toString();}
    private static void appendRank(StringBuilder b,ArrayList<JSONObject> list,boolean plays){int n=0;for(JSONObject t:list){if(plays&&t.optLong("plays")==0)continue;if(n==10)break;b.append(++n).append(". ").append(t.optString("title","Unknown track"));String artist=t.optString("artist");if(!artist.isEmpty())b.append(" — ").append(artist);b.append(" · ").append(plays?t.optLong("plays")+" plays":duration(t.optLong("ms"))).append('\n');}if(n==0)b.append("No listening recorded yet.\n");}
}
