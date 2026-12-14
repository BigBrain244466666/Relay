package com.relaymusic.player;

import android.content.SharedPreferences;
import org.json.JSONObject;

/** Explicit track-specific sound settings, separate from the audio/index. */
final class SongSound {
    private static final String ACTIVE="songSoundActive", BASE="songSoundBase", PREFIX="songSound:";
    private SongSound(){}
    static JSONObject current(SharedPreferences p){
        JSONObject x=new JSONObject();try{x.put("speed",p.getInt("speedPercent",100));x.put("mode",p.getInt("speedMode",0));x.put("volume",p.getInt("volumePercent",100));x.put("reverb",p.getInt("reverbPercent",0));x.put("normalize",p.getBoolean("normalizeAudio",true));}catch(Exception ignored){}return x;
    }
    private static JSONObject parse(String raw,JSONObject fallback){try{return new JSONObject(raw);}catch(Exception ignored){return fallback;}}
    private static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}
    private static void apply(SharedPreferences.Editor e,JSONObject x){e.putInt("speedPercent",clamp(x.optInt("speed",100),50,200)).putInt("speedMode",clamp(x.optInt("mode",0),0,2)).putInt("volumePercent",clamp(x.optInt("volume",100),0,200)).putInt("reverbPercent",clamp(x.optInt("reverb",0),0,100)).putBoolean("normalizeAudio",x.optBoolean("normalize",true));}
    static boolean saved(SharedPreferences p,String id){return id!=null&&!id.isEmpty()&&p.contains(PREFIX+id);}
    static void enter(SharedPreferences p,String id){if(id==null||id.isEmpty())return;String previous=p.getString(ACTIVE,"");JSONObject fallback=current(p);JSONObject base=saved(p,previous)?parse(p.getString(BASE,""),fallback):fallback;JSONObject next=saved(p,id)?parse(p.getString(PREFIX+id,""),base):base;SharedPreferences.Editor e=p.edit().putString(ACTIVE,id).putString(BASE,base.toString());apply(e,next);e.apply();}
    static boolean save(SharedPreferences p,String id){return id!=null&&!id.isEmpty()&&id.equals(p.getString(ACTIVE,""))&&p.edit().putString(PREFIX+id,current(p).toString()).commit();}
    static boolean reset(SharedPreferences p,String id){if(id==null||id.isEmpty()||!id.equals(p.getString(ACTIVE,"")))return false;JSONObject neutral=parse("{\"speed\":100,\"mode\":0,\"volume\":100,\"reverb\":0,\"normalize\":false}",new JSONObject());SharedPreferences.Editor e=p.edit().putString(PREFIX+id,neutral.toString());apply(e,neutral);return e.commit();}
}
