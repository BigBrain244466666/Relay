package com.relaymusic.player;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

/** Android MediaPlayer cannot use our per-connection pinned trust manager. Bridge only one
 * authorized stream over a random loopback URL; network traffic remains pinned TLS. */
final class LocalAudioProxy implements Closeable {
    private final ServerSocket server;private final String token,host,path,pin,cookie;private final boolean shared;
    volatile String error="";private volatile boolean closed;private volatile HttpsURLConnection upstream;private volatile Socket client;
    LocalAudioProxy(String url,String pin,String cookie,boolean shared)throws Exception{
        URI u=new URI(url);host=PinnedConnection.base("https://"+u.getHost()+":"+u.getPort());path=u.getRawPath()+"?"+u.getRawQuery();
        if(!(shared?path.matches("/api/audio-share\\?key=[a-f0-9]{64}"):path.matches("/api/stream\\?id=[A-Za-z0-9_-]{11}")))throw new IOException("Invalid audio URL");
        if(!cookie.matches("relay_device=[A-Za-z0-9_-]{43}"))throw new IOException("Pair this phone first");PinnedConnection.decode(pin);
        this.pin=pin;this.cookie=cookie;this.shared=shared;byte[] random=new byte[24];new SecureRandom().nextBytes(random);StringBuilder t=new StringBuilder();for(byte b:random)t.append(String.format(java.util.Locale.ROOT,"%02x",b&255));token="/"+t;
        server=new ServerSocket();server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),2);
        Thread thread=new Thread(this::serve,"relay-pinned-audio");thread.setDaemon(true);thread.start();
    }
    String url(){return "http://127.0.0.1:"+server.getLocalPort()+token;}
    private static String line(InputStream in)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();for(int i=0;i<8192;i++){int c=in.read();if(c<0)return b.size()==0?null:b.toString("US-ASCII");if(c=='\n')return b.toString("US-ASCII").replace("\r","");b.write(c);}throw new IOException("Request too long");}
    private void serve(){while(!closed){try(Socket s=server.accept()){client=s;s.setSoTimeout(15000);handle(s);}catch(Exception e){if(!closed&&!(e instanceof java.net.SocketException))error=e.getMessage()==null?e.toString():e.getMessage();}finally{client=null;HttpsURLConnection c=upstream;upstream=null;if(c!=null)c.disconnect();}}}
    private void handle(Socket s)throws Exception{
        InputStream request=s.getInputStream();OutputStream out=s.getOutputStream();String first=line(request);if(first==null)return;String[] parts=first.split(" ");if(parts.length!=3||!parts[1].equals(token)||!(parts[0].equals("GET")||parts[0].equals("HEAD")))return;
        String range=null;for(int i=0;i<64;i++){String h=line(request);if(h==null||h.isEmpty())break;if(h.toLowerCase(java.util.Locale.ROOT).startsWith("range:"))range=h.substring(6).trim();}
        boolean head=parts[0].equals("HEAD");
        if(head&&!shared){out.write("HTTP/1.1 200 OK\r\nContent-Type: audio/mpeg\r\nAccept-Ranges: none\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));return;}
        HttpsURLConnection c=PinnedConnection.open(host,path,pin);upstream=c;if(closed){c.disconnect();return;}c.setRequestProperty("Cookie",cookie);c.setRequestProperty("X-Relay-Authorized","true");c.setRequestProperty("Accept-Encoding","identity");if(shared&&range!=null&&range.matches("bytes=[0-9]*-[0-9]*"))c.setRequestProperty("Range",range);
        int code=c.getResponseCode();if(code!=200&&code!=206){error="PC returned HTTP "+code;try(InputStream err=c.getErrorStream()){if(err!=null){byte[] b=new byte[4096];int n=err.read(b);if(n>0)error+=" • "+new String(b,0,n,StandardCharsets.UTF_8);}}catch(Exception ignored){}out.write(("HTTP/1.1 "+code+" Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));return;}
        StringBuilder h=new StringBuilder("HTTP/1.1 "+code+(code==206?" Partial Content":" OK")+"\r\nConnection: close\r\n");
        for(String k:new String[]{"Content-Type","Content-Length","Content-Range","Accept-Ranges"}){String v=c.getHeaderField(k);if(v!=null&&!v.contains("\r")&&!v.contains("\n"))h.append(k).append(": ").append(v).append("\r\n");}boolean chunked=c.getContentLengthLong()<0&&!head;if(chunked)h.append("Transfer-Encoding: chunked\r\n");h.append("\r\n");out.write(h.toString().getBytes(StandardCharsets.US_ASCII));out.flush();if(head)return;
        try(InputStream in=c.getInputStream()){byte[] b=new byte[32768];int n;while(!closed&&(n=in.read(b))!=-1){if(chunked)out.write((Integer.toHexString(n)+"\r\n").getBytes(StandardCharsets.US_ASCII));out.write(b,0,n);if(chunked)out.write("\r\n".getBytes(StandardCharsets.US_ASCII));out.flush();}if(chunked&&!closed){out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));out.flush();}}
    }
    public void close(){closed=true;try{server.close();}catch(Exception ignored){}Socket s=client;if(s!=null)try{s.close();}catch(Exception ignored){}HttpsURLConnection c=upstream;if(c!=null)c.disconnect();}
}
