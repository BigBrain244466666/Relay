package com.relaymusic.player;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.util.Map;
final class RelayPlayer extends RelayPlayerBase {
    private final MediaPlayer p=new MediaPlayer();
    @Override boolean output(android.media.AudioDeviceInfo device){return p.setPreferredDevice(device);}
    RelayPlayer(Context c){p.setOnPreparedListener(x->{if(prepared!=null)prepared.call(this);});p.setOnCompletionListener(x->{if(completed!=null)completed.call(this);});p.setOnSeekCompleteListener(x->{if(seeked!=null)seeked.call(this);});p.setOnErrorListener((x,w,e)->failure!=null&&failure.call(this,w,e));}
    void setAudioAttributes(AudioAttributes a){p.setAudioAttributes(a);} void setWakeMode(Context c,int mode){p.setWakeMode(c,mode);}
    void setDataSource(String path)throws Exception{p.setDataSource(path);} void setDataSource(Context c,Uri u)throws Exception{p.setDataSource(c,u);} void setDataSource(Context c,Uri u,Map<String,String> h)throws Exception{p.setDataSource(c,u,h);}
    void prepareAsync(){p.prepareAsync();} void start(){p.start();} void pause(){p.pause();} void release(){p.release();}
    boolean isPlaying(){return p.isPlaying();} int getCurrentPosition(){return p.getCurrentPosition();} int getDuration(){return p.getDuration();} int getAudioSessionId(){return p.getAudioSessionId();}
    void seekTo(long pos,int mode){p.seekTo(pos,mode);} void setVolume(float l,float r){p.setVolume(l,r);} void setRate(float rate,float pitch){p.setPlaybackParams(new PlaybackParams().setSpeed(rate).setPitch(pitch).setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL));}
    void attachAuxEffect(int id){p.attachAuxEffect(id);} void setAuxEffectSendLevel(float level){p.setAuxEffectSendLevel(level);}
}
