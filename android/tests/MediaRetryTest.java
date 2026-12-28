package com.relaymusic.player;
import java.io.IOException;
public class MediaRetryTest {
    public static void main(String[] args)throws Exception{
        int[] n={0};long[] delay={0};
        int result=MediaRetry.run(()->{if(++n[0]<4)throw new IOException("HTTP Error 503");return 7;},ms->delay[0]+=ms);
        if(result!=7||delay[0]!=2800||n[0]!=4)throw new AssertionError();
        for(String why:new String[]{"timed out","403 even after timeout","429","sign in","disk full"}){
            n[0]=0;
            try{MediaRetry.run(()->{n[0]++;throw new IOException(why);},ms->{});throw new AssertionError();}
            catch(IOException correct){if(n[0]!=(why.equals("timed out")?4:1))throw new AssertionError();}
        }
        System.out.println("Network retry checks passed");
    }
}
