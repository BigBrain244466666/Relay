package com.relaymusic.player;

import org.json.*;
import java.util.*;
import java.io.File;

/** One immutable-by-convention view per revision. All filesystem work stays on the index worker. */
final class BrowseIndex {
    final ArrayList<JSONObject> saved=new ArrayList<>(),local=new ArrayList<>(),history=new ArrayList<>();
    final HashMap<String,Long> lengths=new HashMap<>();
    final HashMap<String,String> search=new HashMap<>();
    final long generation;
    long bytes,seconds;
    int unknown;
    BrowseIndex(long generation){this.generation=generation;}
    void index(JSONObject row){
        search.put(row.optString("id"),(row.optString("title")+" "+row.optString("artist")+" "+row.optString("album")+" "+row.optString("folder")).toLowerCase(Locale.ROOT));
    }
    static BrowseIndex create(long revision,JSONObject metadata,List<JSONObject> device,File[] files,java.util.function.Function<String,String> filename){
        return fromSizes(revision,metadata,device,sizes(files),filename);
    }
    static Map<String,Long> sizes(File[] files){
        HashMap<String,Long> disk=new HashMap<>();
        for(File f:files)if(f.getName().endsWith(".audio")&&f.isFile()){
            long n=f.length();if(n>0)disk.putIfAbsent(f.getName(),n);
        }
        return Collections.unmodifiableMap(disk);
    }
    static BrowseIndex fromSizes(long revision,JSONObject metadata,List<JSONObject> device,Map<String,Long> disk,java.util.function.Function<String,String> filename){
        BrowseIndex view=new BrowseIndex(revision);
        for(Iterator<String> it=metadata.keys();it.hasNext();){
            String id=it.next();JSONObject t=metadata.optJSONObject(id);
            if(t==null||id.startsWith("device-"))continue;
            Long n=disk.get(filename.apply(id));
            if(n!=null){
                try{t.put("id",id);}catch(JSONException ignored){}
                view.saved.add(t);view.lengths.put(id,n);view.bytes+=n;
                double duration=t.optDouble("duration",0);
                if(Double.isFinite(duration)&&duration>0)view.seconds+=(long)duration;else view.unknown++;
                view.index(t);
            }
            if(n!=null||t.optString("youtubeId").matches("[A-Za-z0-9_-]{11}"))view.history.add(t);
        }
        for(JSONObject source:device){
            String id=source.optString("id");
            JSONObject row=LocalTrackFields.merge(source,metadata.optJSONObject(id));
            view.local.add(row);view.history.add(row);view.index(row);
        }
        view.saved.sort((a,b)->Long.compare(b.optLong("used"),a.optLong("used")));
        view.history.sort((a,b)->Long.compare(b.optLong("played"),a.optLong("played")));
        return view;
    }
    boolean matches(String id,String[] terms){
        String text=search.get(id);if(text==null)return false;
        for(String term:terms)if(!text.contains(term))return false;
        return true;
    }
}
