package com.relaymusic.player;
/** Retry with a bounded interval, not a permanently exhausted retry count. */
final class CaptureRecovery {
    private long nextAttempt=0, silentSince=-1;
    private int zeroRestarts=0, failures=0;
    boolean canAttach(long now){return now>=nextAttempt;}
    void failed(long now){nextAttempt=now+Math.min(8000L,500L<<Math.min(failures++,4));silentSince=-1;}
    void attached(){silentSince=-1;failures=0;}
    void reset(){nextAttempt=0;silentSince=-1;zeroRestarts=failures=0;}
    void resume(){reset();}
    boolean stalled(long now,boolean signal){
        if(signal){silentSince=-1;zeroRestarts=0;return false;}
        if(silentSince<0)silentSince=now;
        long timeout=Math.min(30000L,3000L<<Math.min(zeroRestarts,4));
        if(now-silentSince>=timeout){zeroRestarts++;silentSince=-1;return true;}
        return false;
    }
}
