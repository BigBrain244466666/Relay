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
    static String toLrc(String vtt)throws IOException{
        StringBuilder out=new StringBuilder();String last="";double end=-1;
        for(String block:vtt.replace("\r","").split("\n\\s*\n")){
            String[] lines=block.split("\n");
            for(int i=0;i<lines.length;i++){
                if(!lines[i].contains("-->"))continue;
                try{
                    String[] times=lines[i].split("-->",2);
                    double start=seconds(times[0]),until=seconds(times[1]);
                    if(!(start>=0&&until>start&&Double.isFinite(until)))break;
                    StringBuilder words=new StringBuilder();String tail="";
                    for(int j=i+1;j<lines.length;j++){
                        String part=lines[j].replaceAll("<[^>]+>","").replace("&nbsp;"," ").replace("&lt;","<")
                            .replace("&gt;",">").replace("&#39;","'").replace("&apos;","'").replace("&quot;","\"")
                            .replace("&amp;","&").replaceAll("\\s+"," ").trim();
                        if(part.isEmpty()||j==i+1&&j+1<lines.length&&part.equals(last)&&start<end+.08)continue;
                        if(words.length()>0)words.append(' ');
                        words.append(part);tail=part;
                    }
                    String text=words.toString();
                    if(text.isEmpty())break;
                    if(text.equals(last)&&start<end+.08){end=Math.max(end,until);break;}
                    if(end>=0&&start-end>1.2)out.append(mark(end)).append('\n');
                    out.append(mark(start)).append(text).append('\n');last=tail;end=until;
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
