package com.relaymusic.player;
/** Android AudioManager focus constants: gain=1, loss=-1, transient=-2, duck=-3. */
final class AudioInterruption {
    static final int NONE=0, PAUSE=1, RESUME=2, STOP=3;
    private boolean pending;
    int change(int focus, boolean wantsPlayback){
        if(focus==-1){boolean stop=pending||wantsPlayback;pending=false;return stop?STOP:NONE;}
        if(focus==-2||focus==-3){if(pending||!wantsPlayback)return NONE;pending=true;return PAUSE;}
        if(focus==1&&pending){pending=false;return RESUME;}
        return NONE;
    }
    boolean waiting(){return pending;}
    void cancel(){pending=false;}
}
