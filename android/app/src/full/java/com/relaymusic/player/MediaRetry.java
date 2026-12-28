package com.relaymusic.player;

import java.util.Locale;
import java.util.concurrent.Callable;

/** Retry a transient failure before handing a stream to the player.
 * The downloader owns partial files. Never sleep while holding the engine lock. */
final class MediaRetry {
    interface Wait {void sleep(long ms) throws InterruptedException;}
    static <T> T run(Callable<T> op)throws Exception{return run(op,Thread::sleep);}
    static <T> T run(Callable<T> op,Wait wait)throws Exception{
        for(int attempt=0;;attempt++){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            try{return op.call();}
            catch(Exception ex){
                if(attempt>=3||ex instanceof InterruptedException||ex instanceof java.util.concurrent.CancellationException||!temporary(ex))throw ex;
                wait.sleep(400L<<attempt);
            }
        }
    }
    private static boolean temporary(Exception e){
        String s=String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT);
        for(String x:new String[]{"403","429","401 unauthorized","forbidden","sign in","sign-in","captcha","too many requests","private video","not a bot","cancelled","canceled","no space left","storage limit"})
            if(s.contains(x))return false;
        if(e instanceof java.net.SocketTimeoutException||e instanceof java.net.UnknownHostException||e instanceof java.net.ConnectException)return true;
        for(String x:new String[]{"timeout","timed out","connection reset","connection refused","connection aborted","network is unreachable","remote end closed","temporary failure","failed to resolve","name or service not known","unable to resolve host","incomplete read","incompleteread","http error 408","http error 500","http error 502","http error 503","http error 504","bytes read"})
            if(s.contains(x))return true;
        return false;
    }
}
