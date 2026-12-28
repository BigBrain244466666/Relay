package com.relaymusic.player;
/** Android AudioManager focus constants: gain=1, loss=-1, transient=-2, duck=-3. */
final class AudioInterruption {
    static final int NONE=0, PAUSE=1, RESUME=2, STOP=3, DUCK=4, UNDUCK=5;
    private boolean pending,ducked;
    int change(int focus, boolean wantsPlayback){
        if(focus==-1){ducked=false;boolean stop=pending||wantsPlayback;pending=false;return stop?STOP:NONE;}
        if(focus==-3){if(pending||!wantsPlayback||ducked)return NONE;ducked=true;return DUCK;}
        if(focus==-2){ducked=false;if(pending||!wantsPlayback)return NONE;pending=true;return PAUSE;}
        if(focus==1&&pending){pending=false;ducked=false;return RESUME;}
        if(focus==1&&ducked){ducked=false;return UNDUCK;}
        return NONE;
    }
    boolean ducked(){return ducked;}
    boolean waiting(){return pending;}
    void cancel(){pending=false;ducked=false;}
}
