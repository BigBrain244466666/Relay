package com.relaymusic.player;
import java.io.*;import java.net.*;import java.util.Arrays;import javax.net.ssl.*;
public class PinSmoke {
 public static void main(String[] a)throws Exception{
  String host=a[0],pin=a[1];String code="abcdefghijklmnopqrstuvwxyzABCDEF";
  String[] invite=PinnedConnection.invite(host+"/#pair="+code+"&pin="+pin);if(!invite[0].equals(host)||!invite[2].equals(pin))throw new AssertionError("invite parsing");
  boolean denied=false;try{PinnedConnection.base(host.replace("https:","http:"));}catch(IOException e){denied=true;}if(!denied)throw new AssertionError("accepted HTTP");
  HttpsURLConnection wrong=PinnedConnection.open(host,"/api/health","0".repeat(64));denied=false;try{wrong.getResponseCode();}catch(SSLException e){denied=true;}finally{wrong.disconnect();}if(!denied)throw new AssertionError("wrong pin accepted");
  HttpsURLConnection good=PinnedConnection.open(host,"/api/health",pin);if(good.getResponseCode()!=200)throw new AssertionError("good pin refused");good.disconnect();
  String key="a".repeat(64);String cookie="relay_device="+"b".repeat(43);
  try(LocalAudioProxy proxy=new LocalAudioProxy(host+"/api/audio-share?key="+key,pin,cookie,true)){
   HttpURLConnection c=(HttpURLConnection)new URL(proxy.url()).openConnection();c.setRequestProperty("Range","bytes=1-3");if(c.getResponseCode()!=206||!Arrays.equals(c.getInputStream().readAllBytes(),new byte[]{2,3,4}))throw new AssertionError("range relay failed");c.disconnect();
  }
  try(LocalAudioProxy proxy=new LocalAudioProxy(host+"/api/stream?id=abcdefghijk",pin,cookie,false)){
   HttpURLConnection c=(HttpURLConnection)new URL(proxy.url()).openConnection();if(c.getResponseCode()!=200||!Arrays.equals(c.getInputStream().readAllBytes(),new byte[]{1,2,3,4}))throw new AssertionError("unknown length streaming failed");c.disconnect();
  }
  System.out.println("PIN, plaintext rejection, loopback range forwarding and chunked streaming passed");
 }
}
