package com.relaymusic.player;
import android.content.Context;
import android.media.AudioAttributes;
import android.net.Uri;
import java.util.Map;
abstract class RelayPlayerBase {
    interface Event { void call(RelayPlayerBase player); }
    interface Failure { boolean call(RelayPlayerBase player,int what,int extra); }
    Event prepared,completed,seeked; Failure failure;
    void setOnPreparedListener(Event e){prepared=e;}
    void setOnCompletionListener(Event e){completed=e;}
    void setOnSeekCompleteListener(Event e){seeked=e;}
    void setOnErrorListener(Failure e){failure=e;}
    abstract boolean output(android.media.AudioDeviceInfo device);
    abstract void setAudioAttributes(AudioAttributes a);
    abstract void setWakeMode(Context c,int mode);
    abstract void setDataSource(String path)throws Exception;
    abstract void setDataSource(Context c,Uri uri)throws Exception;
    abstract void setDataSource(Context c,Uri uri,Map<String,String> headers)throws Exception;
    abstract void prepareAsync(); abstract void start(); abstract void pause(); abstract void release();
    abstract boolean isPlaying(); abstract int getCurrentPosition(); abstract int getDuration(); abstract int getAudioSessionId();
    abstract void seekTo(long position,int mode);
    void seekTo(int position){seekTo(position,android.media.MediaPlayer.SEEK_CLOSEST);}
    abstract void setVolume(float l,float r); abstract void setRate(float rate,float pitch);
    abstract void attachAuxEffect(int effect); abstract void setAuxEffectSendLevel(float level);
    void spatial(float amount,float depth,float speed){}
    void setTrackEffects(float wet,float gain){}
    void spectrumActive(boolean active){}
    void bassOnly(){}
    void spectrumDelay(int ms){}
    PcmAnalysis.Frame frame(){return null;}
    boolean canSeek(){return getDuration()>0;}
}
