package com.relaymusic.player;
import org.json.JSONObject;
/** Only user-editable metadata can override MediaStore. Never replace source URI or duration. */
final class LocalTrackFields {
    static final String[] FIELDS={"title","artist","album","date","folder","playlists","favorite","favoriteClock","played","playedClock","position","positionClock","used"};
    static boolean allowed(String field){for(String f:FIELDS)if(f.equals(field))return true;return false;}
    static JSONObject merge(JSONObject source,JSONObject edits){try{JSONObject result=new JSONObject(source.toString());if(edits!=null)for(String f:FIELDS)if(edits.has(f))result.put(f,edits.get(f));return result;}catch(Exception e){return source;}}
}
