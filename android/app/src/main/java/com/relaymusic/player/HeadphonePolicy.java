package com.relaymusic.player;
/** Pure transition logic. Never resume a manually paused or replaced track. */
final class HeadphonePolicy {
    static final int NONE=0, PAUSE=1, RESUME=2;
    private boolean connected, pending;
    void initialize(boolean present){connected=present;pending=false;}
    int update(boolean present,boolean wantsPlayback){
        if(present==connected)return NONE;
        connected=present;
        if(!present){pending=wantsPlayback;return pending?PAUSE:NONE;}
        boolean resume=pending;pending=false;return resume?RESUME:NONE;
    }
    void cancel(){pending=false;}
    boolean waiting(){return pending;}
}
