package com.relaymusic.player;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.*;
import javax.net.ssl.*;
import java.util.*;

/** Trust exactly the certificate fingerprint obtained out of band from the PC. */
final class PinnedConnection {
    static String base(String link) throws Exception {
        URI u=new URI(link.trim());
        if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getPort()!=8766||u.getHost()==null||u.getQuery()!=null||!(u.getPath().isEmpty()||u.getPath().equals("/")))throw new IOException("Use the secure https://IP:8766 pairing link from Relay 4.6.");
        if(InternetTunnel.isRoute(u.getHost()))return "https://"+u.getHost()+":8766";
        String[] a=u.getHost().split("\\.",-1);if(a.length!=4)throw new IOException("Invalid private IPv4 address");int[] v=new int[4];
        for(int i=0;i<4;i++){if(!a[i].matches("[0-9]{1,3}"))throw new IOException("Invalid IPv4 address");v[i]=Integer.parseInt(a[i]);if(v[i]>255||!a[i].equals(Integer.toString(v[i])))throw new IOException("Invalid IPv4 address");}
        if(!(v[0]==10||v[0]==192&&v[1]==168||v[0]==172&&v[1]>=16&&v[1]<=31||v[0]==100&&v[1]>=64&&v[1]<=127||v[0]==169&&v[1]==254))throw new IOException("Only private network addresses are supported");
        return "https://"+u.getHost()+":8766";
    }
    static String[] invite(String raw)throws Exception {
        String host=base(raw);String frag=new URI(raw.trim()).getRawFragment();
        if(frag==null||!frag.matches("pair=[A-Za-z0-9_-]{32}&pin=[a-f0-9]{64}(&alt=[0-9.,]{1,100})?"))throw new IOException("Paste the full secure pairing link, including its certificate fingerprint.");
        String[] parts=frag.split("&");return new String[]{host,parts[0].substring(5),parts[1].substring(4)};
    }
    static java.util.List<String> candidates(String raw)throws Exception {
        String[] parsed=invite(raw);LinkedHashSet<String> found=new LinkedHashSet<>();found.add(parsed[0]);String frag=new URI(raw.trim()).getRawFragment();
        int pos=frag.indexOf("&alt=");if(pos>=0)for(String ip:frag.substring(pos+5).split(",")){if(found.size()>=6)break;found.add(base("https://"+ip+":8766"));}
        return new ArrayList<>(found);
    }
    static byte[] decode(String pin)throws IOException{if(pin==null||!pin.matches("[a-f0-9]{64}"))throw new IOException("Secure pairing required. Re-pair with the computer.");byte[] bytes=new byte[32];for(int i=0;i<32;i++)bytes[i]=(byte)Integer.parseInt(pin.substring(i*2,i*2+2),16);return bytes;}
    private static String cachedPin="";private static SSLSocketFactory cached;
    static synchronized SSLSocketFactory factory(String pin)throws Exception{
        if(cached!=null&&pin.equals(cachedPin))return cached;
        final byte[] expected=decode(pin);
        X509TrustManager trust=new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkClientTrusted(X509Certificate[] chain,String auth)throws CertificateException{throw new CertificateException("Client certificates not supported");}
            public void checkServerTrusted(X509Certificate[] chain,String auth)throws CertificateException{
                if(chain==null||chain.length==0)throw new CertificateException("Missing Relay certificate");
                chain[0].checkValidity();try{if(!MessageDigest.isEqual(expected,MessageDigest.getInstance("SHA-256").digest(chain[0].getEncoded())))throw new CertificateException("Relay certificate mismatch. Re-pair using a link from your PC.");}catch(java.security.GeneralSecurityException e){throw new CertificateException(e);}
            }
        };
        SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(null,new TrustManager[]{trust},new SecureRandom());cached=ctx.getSocketFactory();cachedPin=pin;return cached;
    }
    static HttpsURLConnection open(String host,String path,String pin)throws Exception{
        String origin=base(host);if(!origin.equals(host)||!path.startsWith("/api/")||path.contains("\r")||path.contains("\n"))throw new IOException("Invalid Relay endpoint");
        URL url=new URL(origin+path);final String expectedHost=url.getHost();
        return configure((HttpsURLConnection)url.openConnection(InternetTunnel.isRoute(expectedHost)?InternetTunnel.proxy(expectedHost):Proxy.NO_PROXY),expectedHost,pin);
    }
    static HttpsURLConnection configure(HttpsURLConnection c,String expectedHost,String pin)throws Exception{
        c.setSSLSocketFactory(factory(pin));
        // The private identity is authenticated by the exact leaf pin above; IPs can change.
        c.setHostnameVerifier((name,session)->{if(!expectedHost.equals(name))return false;try{return MessageDigest.isEqual(decode(pin),MessageDigest.getInstance("SHA-256").digest(session.getPeerCertificates()[0].getEncoded()));}catch(Exception e){return false;}});
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(90000);return c;
    }
}
