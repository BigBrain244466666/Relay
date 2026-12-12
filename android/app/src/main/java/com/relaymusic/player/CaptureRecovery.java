package com.relaymusic.player;
/** Bounded retry policy for an audio effect that fails to attach or returns stale zero frames. */
final class CaptureRecovery {
    private long nextAttempt=0, silentSince=-1;
    private int zeroRestarts=0;
    boolean canAttach(long now){return now>=nextAttempt;}
    void failed(long now){nextAttempt=now+500;silentSince=-1;}
    void attached(){silentSince=-1;}
    void reset(){nextAttempt=0;silentSince=-1;zeroRestarts=0;}
    void resume(){silentSince=-1;zeroRestarts=0;}
    boolean stalled(long now,boolean signal){
        if(signal){silentSince=-1;zeroRestarts=0;return false;}
        if(silentSince<0)silentSince=now;
        if(zeroRestarts<2&&now-silentSince>=3000){zeroRestarts++;silentSince=-1;return true;}
        return false;
    }
}
