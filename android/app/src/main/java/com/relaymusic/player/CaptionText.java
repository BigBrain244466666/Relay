package com.relaymusic.player;
import java.util.Locale;
import java.io.IOException;
final class CaptionText {
 static String toLrc(String vtt)throws IOException{StringBuilder result=new StringBuilder();String last="";for(String block:vtt.replace("\r","").split("\n\\s*\n")){String[] lines=block.split("\n");for(int i=0;i<lines.length;i++){if(!lines[i].contains("-->"))continue;try{double seconds=0;for(String piece:lines[i].split("-->")[0].trim().split(":"))seconds=seconds*60+Double.parseDouble(piece);StringBuilder words=new StringBuilder();for(int j=i+1;j<lines.length;j++)words.append(lines[j]).append(' ');String text=words.toString().replaceAll("<[^>]+>","").replace("&amp;","&").replace("&lt;","<").replace("&gt;",">").replace("&nbsp;"," ").trim();if(!text.isEmpty()&&!text.equals(last)){result.append(String.format(Locale.ROOT,"[%d:%05.2f]%s\n",(int)(seconds/60),seconds%60,text));last=text;}}catch(NumberFormatException ignored){}break;}}if(result.length()==0)throw new IOException("No usable captions");if(result.length()>1500000)throw new IOException("Captions too long");return result.toString();}
}
