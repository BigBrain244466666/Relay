package com.relaymusic.player;

import android.content.SharedPreferences;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import org.json.*;

/** Probe only the PC's authenticated addresses. Never disable VPN or relax certificate pinning. */
final class RelayRoute {
    private static String lastOrigin="", lastPin="", lastCookie="";
    private static long checked=0, revision=0;
    static synchronized void invalidate(){checked=0;revision++;}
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
    static synchronized void remember(SharedPreferences p, String origin, String pin, String cookie, boolean newPair){
        SharedPreferences.Editor e=p.edit().putString("host",origin).putString("pin",pin).putString("cookie",cookie);
        if(newPair)e.remove("relayAddresses");e.commit();invalidate();
    }
    private static final class Route {
        final String origin;
        final JSONArray addresses;
        Route(String name,JSONArray list){origin=name;addresses=list;}
    }
    private static Route probe(String origin,String pin,String cookie,Set<HttpsURLConnection> active)throws Exception{
        boolean internet=InternetTunnel.isRoute(new URI(origin).getHost());
        for(String path:new String[]{"/api/connection","/api/health"}){
            if(Thread.interrupted())throw new InterruptedException();
            HttpsURLConnection c=PinnedConnection.open(origin,path,pin);
            active.add(c);
            try{
                c.setRequestProperty("Cookie",cookie);
                c.setConnectTimeout(internet?25000:3500);
                c.setReadTimeout(internet?25000:5000);
                int code=c.getResponseCode();
                if(code==401||code==403)throw new SecurityException();
                if(code==404&&path.equals("/api/connection"))continue;
                if(code!=200)throw new IOException("PC returned HTTP "+code);
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                try(InputStream in=c.getInputStream()){
                    byte[] b=new byte[4096];int n;
                    while((n=in.read(b))!=-1){
                        if(out.size()+n>65536)throw new IOException("Connection response too large");
                        out.write(b,0,n);
                    }
                }
                return new Route(origin,new JSONObject(out.toString("UTF-8")).optJSONArray("addresses"));
            }finally{active.remove(c);c.disconnect();}
        }
        throw new IOException("No compatible route");
    }
    private static Route race(Set<String> addresses,String pin,String cookie)throws Exception{
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(6,addresses.size()));
        CompletionService<Route> results=new ExecutorCompletionService<>(pool);
        Set<HttpsURLConnection> active=Collections.newSetFromMap(new ConcurrentHashMap<HttpsURLConnection,Boolean>());
        boolean auth=false,cert=false;
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(28);
        try{
            int sent=0;
            for(String origin:addresses){
                // Give the last successful route a short head start. Race the rest if necessary.
                final int index=sent++;
                results.submit(()->{
                    if(index>0)Thread.sleep(140);
                    return probe(origin,pin,cookie,active);
                });
            }
            for(int i=0;i<sent;i++){
                Future<Route> f=results.poll(deadline-System.nanoTime(),TimeUnit.NANOSECONDS);
                if(f==null)break;
                try{return f.get();}
                catch(ExecutionException ex){
                    auth|=ex.getCause() instanceof SecurityException;
                    cert|=ex.getCause() instanceof SSLHandshakeException;
                }
            }
        }finally{
            pool.shutdownNow();
            if(!active.isEmpty())new Thread(()->{for(HttpsURLConnection c:active)c.disconnect();},"Relay route cleanup").start();
        }
        if(auth)throw new IOException("PC rejected the pairing. Scan a new QR code.");
        if(cert)throw new SSLHandshakeException("Relay certificate mismatch or TLS failure. Verify the PC and re-pair.");
        throw new IOException("PC unreachable. Check Wi-Fi or Relay Connect and try again.");
    }
    private static final Object connectionLock=new Object();
    static String resolve(SharedPreferences p,boolean force)throws Exception{
        synchronized(connectionLock){
            final String host,pin,cookie;
            final long version;
            synchronized(RelayRoute.class){
                host=p.getString("host","");pin=p.getString("pin","");cookie=p.getString("cookie","");
                if(host.isEmpty()||pin.isEmpty()||cookie.isEmpty())throw new IOException("Connect to your PC using its QR code first.");
                if(!force&&checked!=0&&lastPin.equals(pin)&&lastCookie.equals(cookie)&&System.nanoTime()-checked<15_000_000_000L)return lastOrigin;
                version=revision;
                checked=0;
            }
            LinkedHashSet<String> unique=new LinkedHashSet<>();
            unique.add(PinnedConnection.base(host));
            try{addRoutes(unique,new JSONArray(p.getString("relayAddresses","[]")));}catch(JSONException ignored){}
            Route best=race(unique,pin,cookie);
            LinkedHashSet<String> updated=new LinkedHashSet<>();
            updated.add(best.origin);addRoutes(updated,best.addresses);updated.addAll(unique);
            synchronized(RelayRoute.class){
                if(version!=revision||!pin.equals(p.getString("pin",""))||!cookie.equals(p.getString("cookie","")))
                    throw new IOException("Pairing changed. Try again.");
                p.edit().putString("host",best.origin).putString("relayAddresses",new JSONArray(updated).toString()).apply();
                lastOrigin=best.origin;lastPin=pin;lastCookie=cookie;checked=System.nanoTime();
            }
            return best.origin;
        }
    }
    private static void addRoutes(Set<String> dest,JSONArray a){
        if(a==null)return;
        for(int i=0;i<a.length()&&i<12;i++)try{dest.add(PinnedConnection.base(a.getString(i)));}catch(Exception ignored){}
    }
}
