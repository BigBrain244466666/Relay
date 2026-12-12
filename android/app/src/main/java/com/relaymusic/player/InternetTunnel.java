package com.relaymusic.player;

import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import okhttp3.*;
import okio.ByteString;

/** Loopback HTTP CONNECT adapter, carrying the original pinned TLS stream over WSS. */
final class InternetTunnel {
    private static final OkHttpClient CLIENT=new OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).pingInterval(25,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
    private static final Semaphore SLOTS=new Semaphore(8);
    private static ServerSocket listener;
    private static String route="";
    static boolean isRoute(String host){return host!=null&&host.matches("[a-f0-9]{48}\\.(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,62}\\.relay\\.invalid");}
    static synchronized Proxy proxy(String hostname)throws IOException{
        if(!isRoute(hostname))throw new IOException("Invalid internet relay route");
        if(listener==null||listener.isClosed()||!route.equals(hostname)){
            if(listener!=null)listener.close();
            ServerSocket s=new ServerSocket(0,16,InetAddress.getByName("127.0.0.1"));listener=s;route=hostname;
            daemon(()->{while(!s.isClosed())try{Socket c=s.accept();if(!SLOTS.tryAcquire()){c.close();continue;}daemon(()->bridge(c,hostname));}catch(IOException e){break;}});
        }
        return new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1",listener.getLocalPort()));
    }
    static void daemon(Runnable r){Thread t=new Thread(r,"Relay Connect");t.setDaemon(true);t.start();}
    private static String line(InputStream in)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();for(int i=0;i<4096;i++){int v=in.read();if(v<0)throw new EOFException();if(v==10)return b.toString("US-ASCII").replace("\r","");b.write(v);}throw new IOException("Oversize proxy header");}
    private static void bridge(Socket local,String hostname){
        WebSocket ws=null;final CountDownLatch ready=new CountDownLatch(1);final java.util.concurrent.atomic.AtomicBoolean ok=new java.util.concurrent.atomic.AtomicBoolean(false);final java.util.concurrent.atomic.AtomicBoolean done=new java.util.concurrent.atomic.AtomicBoolean(false);
        try{
            local.setSoTimeout(25000);InputStream in=local.getInputStream();OutputStream out=local.getOutputStream();String request=line(in);
            if(!request.equals("CONNECT "+hostname+":8766 HTTP/1.1")&&!request.equals("CONNECT "+hostname+":8766 HTTP/1.0"))throw new IOException("Unsupported tunnel request");
            boolean end=false;for(int i=0;i<40;i++)if(line(in).isEmpty()){end=true;break;}if(!end)throw new IOException("Oversize proxy request");
            String rid=hostname.substring(0,48),service=hostname.substring(49,hostname.length()-".relay.invalid".length());
            Request req=new Request.Builder().url("wss://"+service+"/client/"+rid).build();
            ws=CLIENT.newWebSocket(req,new WebSocketListener(){
                private void finish(){done.set(true);ready.countDown();try{local.close();}catch(IOException ignored){}}
                @Override public void onMessage(WebSocket w,String text){if(text.equals("ready")&&!done.get()){ok.set(true);ready.countDown();}else finish();}
                @Override public void onMessage(WebSocket w,ByteString bytes){try{if(!ok.get()||bytes.size()>65536)throw new IOException("Invalid tunnel frame");out.write(bytes.toByteArray());out.flush();}catch(IOException e){finish();w.cancel();}}
                @Override public void onClosing(WebSocket w,int code,String reason){w.close(1000,null);finish();}
                @Override public void onClosed(WebSocket w,int code,String reason){finish();}
                @Override public void onFailure(WebSocket w,Throwable t,Response response){finish();}
            });
            if(!ready.await(22,TimeUnit.SECONDS)||!ok.get()||done.get())throw new IOException("Internet relay is unavailable");
            out.write("HTTP/1.1 200 Connection established\r\n\r\n".getBytes("US-ASCII"));out.flush();local.setSoTimeout(0);
            byte[] b=new byte[32768];int n;while(!done.get()&&(n=in.read(b))!=-1){while(ws.queueSize()>1048576&&!done.get())Thread.sleep(20);if(done.get()||!ws.send(ByteString.of(b,0,n)))break;}
        }catch(Exception ignored){}finally{done.set(true);if(ws!=null)ws.cancel();try{local.close();}catch(IOException ignored){}SLOTS.release();}
    }
}
