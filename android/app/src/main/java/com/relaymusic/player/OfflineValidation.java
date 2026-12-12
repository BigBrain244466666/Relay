package com.relaymusic.player;
import java.io.IOException;
/** Source duration and exact byte length are independent of container-reported duration. */
final class OfflineValidation {
    static double tolerance(double seconds){return Math.max(3,Math.min(10,seconds*.02));}
    static void duration(double expected,double actual)throws IOException{
        if(!Double.isFinite(actual)||actual<=0)throw new IOException("File contains no playable audio");
        if(Double.isFinite(expected)&&expected>0&&actual+tolerance(expected)<expected)
            throw new IOException("Incomplete audio: expected "+Math.round(expected)+" seconds, received "+Math.round(actual)+". Retry download.");
    }
    static void size(long expected,long actual,long limit)throws IOException{
        if(actual<=0||actual>limit)throw new IOException("Empty audio or track exceeds storage limit");
        if(expected>0&&expected!=actual)throw new IOException("Incomplete audio: expected "+expected+" bytes, received "+actual);
    }
}
