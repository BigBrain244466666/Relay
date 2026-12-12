package com.relaymusic.player;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;
import org.json.JSONObject;
import java.util.*;
final class DeviceMusic {
    private static volatile Map<String,JSONObject> rows=Collections.emptyMap();
    static void clear(){rows=Collections.emptyMap();}
    static boolean isDevice(String id){return id!=null&&id.startsWith("device-");}
    static JSONObject get(String id){JSONObject r=rows.get(id);return r==null?new JSONObject():r;}
    static ArrayList<JSONObject> list(){return new ArrayList<>(rows.values());}
    static Uri uri(String id){String value=get(id).optString("uri");return value.isEmpty()?null:Uri.parse(value);}
    static void scan(Context c)throws Exception{
        Map<String,JSONObject> next=new LinkedHashMap<>();
        Uri collection=MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] columns={"_id","title","artist","album","duration","_size","_display_name","date_modified"};
        try(Cursor cur=c.getContentResolver().query(collection,columns,null,null,"title ASC")){
            if(cur==null)throw new java.io.IOException("Android media library unavailable");
            while(cur.moveToNext()){
                long n=cur.getLong(0);String id="device-"+n;String title=cur.getString(1);if(title==null||title.isEmpty())title=cur.getString(6);
                JSONObject row=new JSONObject();row.put("id",id);row.put("title",title==null?"Audio":title);row.put("artist",cur.getString(2));row.put("album",cur.getString(3));row.put("duration",cur.getLong(4)/1000.0);row.put("size",cur.getLong(5));row.put("date",new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date(cur.getLong(7)*1000L)));row.put("uri",ContentUris.withAppendedId(collection,n).toString());next.put(id,row);
            }
        }
        rows=Collections.unmodifiableMap(next);
    }
}
