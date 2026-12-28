package com.relaymusic.player;
import android.content.Context;
import android.net.Uri;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.AuxEffectInfo;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.datasource.HttpDataSource;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.Collections;
/** Full player owns decoded PCM and uses Media3's software Sonic time stretching. */
@UnstableApi final class RelayPlayer extends RelayPlayerBase {
    private final ExoPlayer p;
    private final Context context;
    private final PcmAnalysis pcm=new PcmAnalysis();
    private final EchoProcessor effects=new EchoProcessor();
    private Uri uri;private Map<String,String> headers=Collections.emptyMap();
    private boolean didPrepare=false,released=false,awaitSeek=false;
    private int effectId;private float wet;
    @Override boolean output(android.media.AudioDeviceInfo device){p.setPreferredAudioDevice(device);return true;}
    RelayPlayer(Context c){
        context=c.getApplicationContext();pcm.requested(false);
        TeeAudioProcessor tap=new TeeAudioProcessor(new TeeAudioProcessor.AudioBufferSink(){
            public void flush(int hz,int channels,int encoding){pcm.configure(hz,channels,encoding==C.ENCODING_PCM_16BIT);}
            public void handleBuffer(ByteBuffer buffer){pcm.accept(buffer);}
        });
        DefaultRenderersFactory renderers=new DefaultRenderersFactory(context){
            @Override protected AudioSink buildAudioSink(Context c,boolean floatOutput,boolean platformSpeed){
                AudioSink sink=new DefaultAudioSink.Builder(c).setEnableFloatOutput(false).setEnableAudioTrackPlaybackParams(false).setAudioProcessors(new AudioProcessor[]{tap,effects}).build();
                return new ForwardingAudioSink(sink){
                    private long streamOffsetUs;
                    @Override public void setOutputStreamOffsetUs(long offset){streamOffsetUs=offset;super.setOutputStreamOffsetUs(offset);}
                    @Override public void flush(){pcm.discontinuity();super.flush();}
                    @Override public void handleDiscontinuity(){pcm.discontinuity();super.handleDiscontinuity();}
                    @Override public boolean handleBuffer(ByteBuffer buffer,long presentationTimeUs,int encodedAccessUnitCount) throws AudioSink.InitializationException,AudioSink.WriteException {
                        pcm.presentation(Math.max(0,presentationTimeUs-streamOffsetUs));return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount);
                    }
                };
            }
        };
        renderers.setEnableDecoderFallback(true);
        p=new ExoPlayer.Builder(context,renderers).setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(8000,24000,200,1400).build()).build();
        p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,true).build());
        p.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),false);
        p.setWakeMode(C.WAKE_MODE_LOCAL);
        p.addListener(new Player.Listener(){
            @Override public void onPlaybackStateChanged(int state){if(released)return;if(state==Player.STATE_READY&&!didPrepare){didPrepare=true;if(prepared!=null)prepared.call(RelayPlayer.this);}else if(state==Player.STATE_ENDED&&completed!=null)completed.call(RelayPlayer.this);}
            @Override public void onPlayerError(PlaybackException e){if(!released&&failure!=null)failure.call(RelayPlayer.this,e.errorCode,0);}
            @Override public void onPositionDiscontinuity(Player.PositionInfo oldPosition,Player.PositionInfo newPosition,int reason){if(!released&&awaitSeek&&reason==Player.DISCONTINUITY_REASON_SEEK){awaitSeek=false;if(seeked!=null)seeked.call(RelayPlayer.this);}}
        });
    }
    void setAudioAttributes(android.media.AudioAttributes a){} // media attributes configured at construction
    void setWakeMode(Context c,int mode){} // wake lock managed by Media3
    void setDataSource(String path){uri=path.startsWith("http://")||path.startsWith("https://")?Uri.parse(path):Uri.fromFile(new File(path));}
    void setDataSource(Context c,Uri u){uri=u;}
    void setDataSource(Context c,Uri u,Map<String,String> h){uri=u;headers=h;}
    void prepareAsync(){DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers).setConnectTimeoutMs(15000).setReadTimeoutMs(30000);ProgressiveMediaSource.Factory factory=new ProgressiveMediaSource.Factory(new DefaultDataSource.Factory(context,http));
        if("https".equals(uri.getScheme())){
            factory.setLoadErrorHandlingPolicy(new DefaultLoadErrorHandlingPolicy(3){
                @Override public long getRetryDelayMsFor(LoadErrorHandlingPolicy.LoadErrorInfo info){
                    if(info.errorCount>3)return C.TIME_UNSET;
                    if(info.exception instanceof HttpDataSource.InvalidResponseCodeException){
                        int status=((HttpDataSource.InvalidResponseCodeException)info.exception).responseCode;
                        if(status!=408&&status!=500&&status!=502&&status!=503&&status!=504)return C.TIME_UNSET;
                    }
                    if(super.getRetryDelayMsFor(info)==C.TIME_UNSET)return C.TIME_UNSET;
                    return 400L<<Math.max(0,info.errorCount-1);
                }
            });
        }
        p.setMediaSource(factory.createMediaSource(MediaItem.fromUri(uri)));p.prepare();
    }
    void start(){p.play();} void pause(){p.pause();} void release(){released=true;p.release();}
    boolean isPlaying(){return p.getPlayWhenReady()&&p.getPlaybackState()!=Player.STATE_ENDED;}
    int getCurrentPosition(){return TimelineMath.clamp(p.getCurrentPosition(),0);} int getDuration(){return TimelineMath.clamp(p.getDuration(),0);} int getAudioSessionId(){return p.getAudioSessionId();}
    boolean canSeek(){return p.isCurrentMediaItemSeekable()&&getDuration()>0;}
    void seekTo(long pos,int mode){awaitSeek=true;p.setSeekParameters(SeekParameters.EXACT);p.seekTo(pos);}
    void setVolume(float l,float r){p.setVolume((l+r)/2);}
    void setRate(float rate,float pitch){p.setPlaybackParameters(new PlaybackParameters(rate,pitch));}
    void attachAuxEffect(int id){effectId=id;p.setAuxEffectInfo(new AuxEffectInfo(id,wet));}
    void setAuxEffectSendLevel(float level){wet=level;p.setAuxEffectInfo(new AuxEffectInfo(effectId,wet));}
    void spatial(float amount,float depth,float speed){effects.spatial(amount,depth,speed);}
    void setTrackEffects(float wet,float gain){effects.settings(wet,gain);}
    void spectrumActive(boolean active){pcm.requested(active);}
    void bassOnly(){pcm.requestBass();}
    PcmAnalysis.Frame frame(){return p.isPlaying()?pcm.at(Math.max(0,p.getCurrentPosition()-Math.round((visualDelayMs-16)*p.getPlaybackParameters().speed))*1000L):null;}
    private int visualDelayMs;
    void spectrumDelay(int ms){visualDelayMs=Math.max(-200,Math.min(500,ms));}
}
