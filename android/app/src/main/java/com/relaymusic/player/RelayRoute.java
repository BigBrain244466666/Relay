package com.relaymusic.player;

import android.content.SharedPreferences;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.*;
import org.json.*;

/** Probe only the PC's authenticated addresses. Never disable VPN or relax certificate pinning. */
final class RelayRoute {
    private static String lastOrigin="", lastPin="", lastCookie="";
    private static long checked=0;
    static synchronized void invalidate(){checked=0;}
    static String pairRoute(java.util.List<String> origins,String pin)throws Exception{
        java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(Math.min(6,origins.size()));
        java.util.concurrent.CompletionService<String> results=new java.util.concurrent.ExecutorCompletionService<>(pool);
        java.util.List<String> failures=new ArrayList<>();
        try{
            for(String origin:origins)results.submit(()->{HttpsURLConnection c=null;try{
                c=PinnedConnection.open(origin,"/api/pair-status",pin);boolean internet=InternetTunnel.isRoute(new URI(origin).getHost());c.setConnectTimeout(internet?25000:4500);c.setReadTimeout(internet?25000:4500);int status=c.getResponseCode();
                // Older desktop versions return 401 for an unknown unauthenticated API.
                if(status==200||status==401||status==404)return origin;
                throw new IOException("HTTP "+status+" (guest mode / pairing access)");
            }catch(Exception e){throw new IOException(origin+": "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()),e);}finally{if(c!=null)c.disconnect();}});
            for(int i=0;i<origins.size();i++){java.util.concurrent.Future<String> f=results.poll(28,java.util.concurrent.TimeUnit.SECONDS);if(f==null)break;try{return f.get();}catch(java.util.concurrent.ExecutionException e){failures.add(e.getCause().getMessage());}}
        }finally{pool.shutdownNow();}
        throw new IOException("No authenticated route to PC. If public Wi-Fi blocks LAN, enable Relay Connect on the PC and scan its Internet QR.\n"+String.join("\n",failures));
    }
    private static boolean vpn(String origin){try{String[] a=new URI(origin).getHost().split("\\.");return a.length==4&&a[0].equals("100")&&Integer.parseInt(a[1])>=64&&Integer.parseInt(a[1])<=127;}catch(Exception e){return false;}}
    static void remember(SharedPreferences p, String origin, String pin, String cookie, boolean newPair){
        SharedPreferences.Editor e=p.edit().putString("host",origin).putString("pin",pin).putString("cookie",cookie);
        if(newPair)e.remove("relayAddresses");e.commit();invalidate();
    }
    static synchronized String resolve(SharedPreferences p,boolean force)throws Exception{
        String host=p.getString("host",""),pin=p.getString("pin",""),cookie=p.getString("cookie","");
        if(host.isEmpty()||pin.isEmpty()||cookie.isEmpty())throw new IOException("Connect to your PC using its QR code first.");
        if(!force&&lastPin.equals(pin)&&lastCookie.equals(cookie)&&System.currentTimeMillis()-checked<15000)return lastOrigin;
        LinkedHashSet<String> unique=new LinkedHashSet<>();unique.add(PinnedConnection.base(host));
        try{JSONArray a=new JSONArray(p.getString("relayAddresses","[]"));for(int i=0;i<a.length()&&i<12;i++)try{unique.add(PinnedConnection.base(a.getString(i)));}catch(Exception ignored){}}catch(Exception ignored){}
        ArrayList<String> candidates=new ArrayList<>(unique);// Try the most recently successful route first.
        String failure="No route to PC";boolean authFailed=false,certFailed=false;
        for(String origin:candidates){HttpsURLConnection c=null;try{
            c=PinnedConnection.open(origin,"/api/connection",pin);c.setRequestProperty("Cookie",cookie);boolean internet=InternetTunnel.isRoute(new URI(origin).getHost());c.setConnectTimeout(internet?25000:3500);c.setReadTimeout(internet?25000:5000);int code=c.getResponseCode();
            if(code==401||code==403){authFailed=true;continue;}
            if(code==404){ // compatibility with 5.0; authenticated health check instead
                c.disconnect();c=PinnedConnection.open(origin,"/api/health",pin);c.setRequestProperty("Cookie",cookie);c.setConnectTimeout(internet?25000:3500);c.setReadTimeout(internet?25000:5000);code=c.getResponseCode();if(code==401||code==403){authFailed=true;continue;}
            }
            if(code!=200){failure="PC returned HTTP "+code;continue;}
            ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>65536)throw new IOException("Connection response too large");out.write(b,0,n);}}
            JSONObject info=new JSONObject(out.toString("UTF-8"));JSONArray advertised=info.optJSONArray("addresses");LinkedHashSet<String> updated=new LinkedHashSet<>();updated.add(origin);if(advertised!=null){for(int i=0;i<advertised.length()&&i<12;i++)try{updated.add(PinnedConnection.base(advertised.getString(i)));}catch(Exception ignored){}}updated.addAll(unique);
            p.edit().putString("host",origin).putString("relayAddresses",new JSONArray(updated).toString()).apply();lastOrigin=origin;lastPin=pin;lastCookie=cookie;checked=System.currentTimeMillis();return origin;
        }catch(SSLHandshakeException e){certFailed=true;}catch(Exception e){failure=e.getMessage()==null?e.toString():e.getMessage();}finally{if(c!=null)c.disconnect();}}
        checked=0;if(authFailed)throw new IOException("PC rejected the pairing. Scan a new QR code.");if(certFailed)throw new SSLHandshakeException("Relay certificate mismatch or TLS failure. Verify the PC and re-pair.");throw new IOException("PC unreachable: "+failure+". Check Relay is awake, Relay Connect is online or LAN TCP 8766 is reachable. Scan the Internet QR if needed.");
    }
}
