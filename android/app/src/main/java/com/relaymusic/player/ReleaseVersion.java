package com.relaymusic.player;
import java.util.*;
final class ReleaseVersion {
    static int[] parse(String s){if(s==null||!s.matches("v?[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}"))return null;String[] p=s.replaceFirst("^v","").split("\\.");return new int[]{Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2])};}
    static int compare(String a,String b){int[] x=parse(a),y=parse(b);if(x==null||y==null)return 0;for(int i=0;i<3;i++){int c=Integer.compare(x[i],y[i]);if(c!=0)return c;}return 0;}
    static String combinedNotes(Map<String,String> releases,String current,String target,boolean complete){
        TreeMap<String,String> history=new TreeMap<>((a,b)->compare(b,a));
        for(Map.Entry<String,String> entry:releases.entrySet()){
            int[] v=parse(entry.getKey());if(v==null||compare(entry.getKey(),current)<=0||compare(entry.getKey(),target)>0)continue;
            String note=entry.getValue();history.putIfAbsent(v[0]+"."+v[1]+"."+v[2],note==null||note.trim().isEmpty()?"No release notes supplied.":note.trim());
        }
        StringBuilder out=new StringBuilder();for(Map.Entry<String,String> entry:history.entrySet()){if(out.length()>0)out.append("\n\n");out.append("v").append(entry.getKey()).append("\n").append(entry.getValue());}
        if(out.length()>128000){out.setLength(128000);out.append("\n\n[More notes on GitHub Releases.]");}
        if(!complete)out.append("\n\n[Release history limit reached; older notes may be missing. See GitHub Releases.]");
        return out.length()==0?"No release notes supplied.":out.toString();
    }
}
