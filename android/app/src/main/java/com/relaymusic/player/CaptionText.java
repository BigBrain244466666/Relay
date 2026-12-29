package com.relaymusic.player;
import java.util.Locale;
import java.io.IOException;

final class CaptionText {
    static double seconds(String s){
        double time=0;
        for(String part:s.trim().split("\\s+")[0].replace(',','.').split(":"))time=time*60+Double.parseDouble(part);
        return time;
    }
    static String mark(double seconds){
        long cs=Math.round(seconds*100);
        return String.format(Locale.ROOT,"[%02d:%02d.%02d]",cs/6000,cs/100%60,cs%100);
    }
    static String key(String word){
        return word.replace('’',(char)39).replace("​","").replace("♪","").toLowerCase(Locale.ROOT).replaceAll("[.,!?…:;。，！？]+$","");
    }
    static String newWords(String previous,String raw,boolean overlapping,boolean singleFirst){
        String[] a=previous.split(" "),b=raw.split(" ");
        int limit=Math.min(64,Math.min(a.length,b.length));
        String[] left=new String[limit],right=new String[limit];
        for(int i=0;i<limit;i++){left[i]=key(a[a.length-limit+i]);right[i]=key(b[i]);}
        outer:for(int n=limit;n>0;n--){
            if(n==1&&!overlapping&&b.length>1&&!singleFirst&&a.length>1)break;
            for(int i=0;i<n;i++)if(!left[limit-n+i].equals(right[i]))continue outer;
            return String.join(" ",java.util.Arrays.copyOfRange(b,n,b.length));
        }
        return raw;
    }
    static String toLrc(String vtt)throws IOException{return toLrc(vtt,true);}
    static String toLrc(String vtt,boolean rolling)throws IOException{
        StringBuilder out=new StringBuilder();String last="";double end=-1;
        for(String block:vtt.replace("\r","").split("\n\\s*\n")){
            String[] lines=block.split("\n");
            for(int i=0;i<lines.length;i++){
                if(!lines[i].contains("-->"))continue;
                try{
                    String[] times=lines[i].split("-->",2);
                    double start=seconds(times[0]),until=seconds(times[1]);
                    if(!(start>=0&&until>start&&Double.isFinite(until)))break;
                    StringBuilder words=new StringBuilder();boolean singleFirst=false;
                    for(int j=i+1;j<lines.length;j++){
                        String part=lines[j].replaceAll("<[^>]+>","").replace("&nbsp;"," ").replace("&lt;","<")
                            .replace("&gt;",">").replace("&#39;","'").replace("&apos;","'").replace("&quot;","\"")
                            .replace("&amp;","&").replaceAll("\\s+"," ").trim();
                        if(part.isEmpty())continue;
                        if(rolling&&words.length()>0&&key(words.toString()).equals(key(part)))continue;
                        if(words.length()==0)singleFirst=!part.contains(" ");
                        if(words.length()>0)words.append(' ');
                        words.append(part);
                    }
                    String text=words.toString();
                    if(text.isEmpty())break;
                    String raw=text;
                    if(rolling&&!last.isEmpty()&&start<end+.16){
                        text=newWords(last,raw,start<end,singleFirst);
                        if(start<end&&raw.contains(" ")&&(" "+key(last)+" ").contains(" "+key(raw)+" "))text="";
                    }
                    if(!text.isEmpty())last=raw;
                    if(text.isEmpty()){end=Math.max(end,until);break;}
                    if(end>=0&&start-end>1.2)out.append(mark(end)).append('\n');
                    out.append(mark(start)).append(text).append('\n');end=Math.max(end,until);
                }catch(NumberFormatException ignored){}
                break;
            }
        }
        if(out.length()==0)throw new IOException("No usable captions");
        out.append(mark(end)).append('\n');
        if(out.length()>1500000)throw new IOException("Captions too long");
        return out.toString();
    }
}
