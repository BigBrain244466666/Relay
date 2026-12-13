package com.relaymusic.player;
import java.util.LinkedHashSet;
final class BulkGroups {
    private BulkGroups(){}
    static String addPlaylist(String existing,String name){LinkedHashSet<String> groups=new LinkedHashSet<>();for(String part:existing.split(",")){String value=part.trim();if(!value.isEmpty())groups.add(value);}if(!name.trim().isEmpty())groups.add(name.trim());return String.join(", ",groups);}
}
