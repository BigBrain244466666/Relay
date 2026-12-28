package com.relaymusic.player;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.util.Map;
final class RelayPlayer extends RelayPlayerBase {
    private final MediaPlayer p=new MediaPlayer();
    // Lite uses the platform decoder. Modulate only the player, never system volume.
    private final android.os.Handler timer=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean started;
    private float left=1,right=1,amount,space,turns;
    private long last;
    private double phase;
    private final Runnable step=new Runnable(){public void run(){
        if(!started||amount==0)return;
        long now=android.os.SystemClock.elapsedRealtime();
        phase+=Math.min(80,now-last)*turns*.002*Math.PI;last=now;
        renderLevel();timer.postDelayed(this,32);
    }};
    private void renderLevel(){
        if(amount==0){p.setVolume(left,right);return;}
        double side=Math.sin(phase)*amount;
        double back=1-.135*space*amount*(1-Math.cos(phase));
        p.setVolume((float)(left*back*(1-.85*Math.max(0,side))),
                    (float)(right*back*(1-.85*Math.max(0,-side))));
    }
    private void stopMotion(){started=false;timer.removeCallbacks(step);}
    @Override void spatial(float w,float d,float t){
        amount=w;space=d;turns=t;timer.removeCallbacks(step);
        if(started){last=android.os.SystemClock.elapsedRealtime();renderLevel();if(w>0)timer.postDelayed(step,32);}
    }
    @Override boolean output(android.media.AudioDeviceInfo device){return p.setPreferredDevice(device);}
    RelayPlayer(Context c){p.setOnPreparedListener(x->{if(prepared!=null)prepared.call(this);});p.setOnCompletionListener(x->{stopMotion();if(completed!=null)completed.call(this);});p.setOnSeekCompleteListener(x->{if(seeked!=null)seeked.call(this);});p.setOnErrorListener((x,w,e)->{stopMotion();return failure!=null&&failure.call(this,w,e);});}
    void setAudioAttributes(AudioAttributes a){p.setAudioAttributes(a);} void setWakeMode(Context c,int mode){p.setWakeMode(c,mode);}
    void setDataSource(String path)throws Exception{p.setDataSource(path);} void setDataSource(Context c,Uri u)throws Exception{p.setDataSource(c,u);} void setDataSource(Context c,Uri u,Map<String,String> h)throws Exception{p.setDataSource(c,u,h);}
    void prepareAsync(){p.prepareAsync();} void start(){p.start();started=true;spatial(amount,space,turns);}
    void pause(){stopMotion();p.pause();} void release(){stopMotion();p.release();}
    boolean isPlaying(){return p.isPlaying();} int getCurrentPosition(){return p.getCurrentPosition();} int getDuration(){return p.getDuration();} int getAudioSessionId(){return p.getAudioSessionId();}
    void seekTo(long pos,int mode){p.seekTo(pos,mode);} void setVolume(float l,float r){left=l;right=r;renderLevel();} void setRate(float rate,float pitch){p.setPlaybackParams(new PlaybackParams().setSpeed(rate).setPitch(pitch).setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL));}
    void attachAuxEffect(int id){p.attachAuxEffect(id);} void setAuxEffectSendLevel(float level){p.setAuxEffectSendLevel(level);}
}
