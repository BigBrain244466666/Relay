package com.relaymusic.player;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.os.*;
import org.json.JSONObject;
import java.util.*;

public class PlaybackService extends Service {
    static volatile String currentId="", title="", error="";
    static volatile float rate=1f;static volatile int position=0,duration=0,audioSessionId=0,volumePercent=100;static volatile boolean seekable=false,playing=false,online=false,loading=false;static volatile long positionTime=0;
    static int displayPosition(){PlaybackService active=activeService;if(active!=null&&Looper.myLooper()==Looper.getMainLooper()&&active.ready&&active.player!=null&&!active.seekMuting){try{return Math.max(0,active.player.getCurrentPosition());}catch(RuntimeException ignored){}}long p=position;if(playing&&(active==null||!active.seekMuting))p+=(long)(Math.max(0,SystemClock.elapsedRealtime()-positionTime)*rate);return TimelineMath.clamp(p,duration);}
    private void snapshot(int p){position=p;positionTime=SystemClock.elapsedRealtime();}
    static final String CHANNEL="relay-playback";
    private RelayPlayerBase player;
    // Android assigns device IDs per connection. Keep the choice in this session only.
    static AudioDeviceInfo preferredOutput;
    static boolean selectOutput(AudioDeviceInfo device){
        PlaybackService s=activeService;
        if(s!=null&&s.player!=null){
            try{
                s.endOverlap();
                if(!s.player.output(device))return false;
                s.applyVolume();
                captureGeneration++;
            }catch(RuntimeException e){return false;}
        }
        preferredOutput=device;
        return true;
    }
    private void applyOutput(){
        if(preferredOutput==null)return;
        for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)){
            if(d.getId()==preferredOutput.getId()&&d.getType()==preferredOutput.getType()){
                if(player.output(d))return;
                break;
            }
        }
        preferredOutput=null;
        throw new IllegalStateException("Selected audio output unavailable. Choose an output and try again.");
    }
    private RelayPlayerBase fadeOutgoing;private int overlapEpoch;private float overlapIn=1f;private long overlapStart;private int overlapMs;
    private int crossfadeSeconds(){return BuildConfig.FULL?Math.max(0,Math.min(12,library.prefs.getInt("crossfadeSeconds",3))):0;}
    private void endOverlap(){overlapEpoch++;overlapIn=1f;RelayPlayerBase old=fadeOutgoing;fadeOutgoing=null;if(old!=null){try{old.setVolume(0,0);old.release();}catch(RuntimeException ignored){}}}
    private final Runnable crossfadeCheck=new Runnable(){public void run(){if(!playing||!ready||online||player==null)return;if(crossfadeSeconds()>0&&!repeatOne&&fadeOutgoing==null&&!pausePending&&!seekMuting&&duration>0){int idx=playQueue.indexOf(currentId);if(idx>=0&&idx+1<playQueue.size()&&library.has(playQueue.get(idx+1))){try{long remaining=(long)((duration-player.getCurrentPosition())/Math.max(.5f,rate));if(remaining>0&&remaining<=Math.min(crossfadeSeconds()*1000L+150,duration*.42f/Math.max(.5f,rate))){advance(1);return;}}catch(RuntimeException ignored){}}}handler.postDelayed(this,250);}};
    private boolean retainOutgoing(String id){endOverlap();if(crossfadeSeconds()==0||online||!playing||!ready||pausePending||seekMuting||player==null||id.equals(currentId)||!library.has(currentId))return false;try{if(!player.isPlaying())return false;fadeOutgoing=player;fadeOutgoing.spectrumActive(false);fadeOutgoing.setVolume(Math.min(.7f,volumePercent/100f)*duckFactor,Math.min(.7f,volumePercent/100f)*duckFactor);player=null;return true;}catch(RuntimeException e){fadeOutgoing=null;return false;}}
    private void beginOverlap(){if(fadeOutgoing==null)return;final int epoch=++overlapEpoch;overlapStart=SystemClock.elapsedRealtime();overlapMs=crossfadeSeconds()*1000;
        try{int remaining=fadeOutgoing.getDuration()-fadeOutgoing.getCurrentPosition();if(remaining>0)overlapMs=Math.min(overlapMs,Math.max(70,(int)(remaining/Math.max(.5f,rate))));}catch(RuntimeException ignored){}
        overlapIn=0;applyVolume();handler.post(new Runnable(){public void run(){if(epoch!=overlapEpoch||fadeOutgoing==null)return;if(!playing||pausePending||overlapMs<=0){endOverlap();applyVolume();return;}float t=Math.min(1f,(SystemClock.elapsedRealtime()-overlapStart)/(float)overlapMs);overlapIn=(float)Math.sin(t*Math.PI/2);try{float v=Math.min(.7f,volumePercent/100f)*duckFactor*(float)Math.cos(t*Math.PI/2);fadeOutgoing.setVolume(v,v);}catch(RuntimeException ignored){}applyVolume();if(t<1)handler.postDelayed(this,16);else{endOverlap();applyVolume();}}});}
private boolean seekMuting=false;private int seekEpoch=0;private static PlaybackService activeService;
    static volatile int captureSampleRate=44100;static volatile String captureStatus="Waiting for decoded audio";static volatile long captureGeneration=0;
    static float libraryBass(){
        PlaybackService s=activeService;
        if(s==null||s.player==null||!playing||s.seekMuting)return 0;
        s.player.bassOnly();s.player.spectrumDelay(s.library.prefs.getInt("visualDelayMs",0));
        PcmAnalysis.Frame f=s.player.frame();
        if(f==null)return 0;
        return f.fft==null?f.bass:SpectrumSignal.motionPeak(f.fft,f.hz,36,130);
    }
    static byte[] spectrumSample(){PlaybackService s=activeService;if(s==null||s.player==null||!playing||s.seekMuting)return null;s.player.spectrumActive(true);s.player.spectrumDelay(s.library.prefs.getInt("visualDelayMs",0));PcmAnalysis.Frame f=s.player.frame();if(f==null||f.fft==null){captureStatus="Waiting for decoded audio";return null;}captureSampleRate=f.hz;captureStatus="";return f.fft;}
    static void spectrumActive(boolean on){PlaybackService s=activeService;if(s!=null&&s.player!=null)s.player.spectrumActive(on);}
    static void retrySpectrum(){captureStatus="Waiting for decoded audio";spectrumActive(true);}
    private static final java.util.concurrent.ExecutorService historyWriter=java.util.concurrent.Executors.newSingleThreadExecutor();
    private void recordPlay(String id){
        long time=System.currentTimeMillis();Library target=library;
        historyWriter.execute(()->{try{target.markPlayed(id,time);}catch(RuntimeException e){android.util.Log.w("Relay","History write failed",e);}});
    }
    private final java.util.concurrent.ExecutorService levelWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> levelTask;private float trackGain=1f;private boolean levelPending=false;
    private float duckFactor=1f;private int duckEpoch=0;private float transportFade=1f;private int transportEpoch=0;private boolean pausePending=false;
    private android.media.audiofx.LoudnessEnhancer boost;private int boostSession;private MediaSession session;private Library library;private AudioManager manager;private AudioFocusRequest focus;private boolean ready=false;private final Handler handler=new Handler(Looper.getMainLooper());private boolean completed=false;private String onlineArtist="";private boolean playWhenPrepared=false;private boolean repeatOne=false;private Intent onlineIntent;private ArrayList<String> playQueue=new ArrayList<>();private int streamGeneration=0;private final java.util.concurrent.ExecutorService resolver=java.util.concurrent.Executors.newSingleThreadExecutor();
    // No frequent background polling. The UI and MediaSession extrapolate from the last sample.
    private ListeningStats listeningStats; private final ListeningClock listeningClock=new ListeningClock();
    private final Runnable listeningTick=new Runnable(){public void run(){sampleListening();if(playing)handler.postDelayed(this,2000);}};
    private void sampleListening(){if(listeningStats==null)return;try{boolean active=playing&&ready&&!completed&&!seekMuting&&player!=null&&player.isPlaying();long ms=listeningClock.sample(currentId,SystemClock.elapsedRealtime(),active?player.getCurrentPosition():0,rate,active);if(ms>0)listeningStats.record(currentId,title,online?onlineArtist:library.get(currentId).optString("artist"),ms);}catch(Exception ignored){listeningClock.reset();}}
    private void stopListeningSample(){sampleListening();handler.removeCallbacks(listeningTick);listeningClock.reset();if(listeningStats!=null)listeningStats.flush();}
    static void stopForStudio(){PlaybackService s=activeService;if(s!=null){s.pauseInternal(false);s.stopSelf();}}
    static void flushListening(){PlaybackService s=activeService;if(s!=null&&s.listeningStats!=null){s.sampleListening();s.listeningStats.flush();}}
    private final Runnable tick=new Runnable(){public void run(){if(!playing||!ready||player==null)return;save();if(listeningStats!=null)listeningStats.flush();if(CoverArt.savedStamp(library,currentId)!=notificationArtStamp)update();handler.postDelayed(this,30000);}};
    private final Runnable idleStop=()->{if(!playing)stopSelf();};
    private void schedulePlayback(){handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);if(playing)handler.postDelayed(tick,30000);else if(!headphonePolicy.waiting()&&!interruption.waiting())handler.postDelayed(idleStop,300000);}
    // Only confirmed changes to personal audio outputs can trigger automatic playback changes.
    private final AudioInterruption interruption=new AudioInterruption();
    private final HeadphonePolicy headphonePolicy=new HeadphonePolicy();
    private boolean routeInitialized=false;
    private boolean isPersonalOutput(AudioDeviceInfo d){
        if(!d.isSink())return false;
        switch(d.getType()){
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_HEARING_AID:
                return true;
            default:return false; // generic USB, docks, chargers and speaker outputs are not headphones
        }
    }
    private boolean headphonesConnected(){for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))if(isPersonalOutput(d))return true;return false;}
    private final Runnable routeCheck=()->checkHeadphones();
    private void checkHeadphones(){
        if(manager==null)return;
        boolean connected=headphonesConnected();
        if(!routeInitialized){headphonePolicy.initialize(connected);routeInitialized=true;return;}
        int action=headphonePolicy.update(connected,playing||playWhenPrepared||interruption.waiting());
        if(action==HeadphonePolicy.PAUSE){pauseInternal(interruption.waiting());}
        else if(action==HeadphonePolicy.RESUME){if(!completed&&!currentId.isEmpty()&&!interruption.waiting()){applyVolume();resume();}}
    }
    private void scheduleRouteCheck(){handler.removeCallbacks(routeCheck);handler.postDelayed(routeCheck,250);}
    private final BroadcastReceiver noisy=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())){endOverlap();checkHeadphones();scheduleRouteCheck();}}};
    private final AudioDeviceCallback devices=new AudioDeviceCallback(){
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added){if(BuildConfig.FULL&&ready)retrySpectrum();scheduleRouteCheck();}
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed){
            for(AudioDeviceInfo d:removed)if(preferredOutput!=null&&d.getId()==preferredOutput.getId()){
                headphonePolicy.cancel();cancelInterruption();pauseInternal(false);
                preferredOutput=null;
                if(player!=null)try{player.output(null);}catch(RuntimeException ignored){}
            }
            endOverlap();applyVolume();if(BuildConfig.FULL&&ready)retrySpectrum();checkHeadphones();scheduleRouteCheck();}
    };
    @Override public void onCreate(){super.onCreate();activeService=this;library=new Library(this);listeningStats=new ListeningStats(this);repeatOne=library.prefs.getBoolean("repeatOne",false);rate=BuildConfig.FULL?Math.max(50,Math.min(200,library.prefs.getInt("speedPercent",100)))/100f:1f;volumePercent=BuildConfig.FULL?library.prefs.getInt("volumePercent",100):100;manager=(AudioManager)getSystemService(AUDIO_SERVICE);NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Music playback",NotificationManager.IMPORTANCE_LOW));session=new MediaSession(this,"RelayMusic");session.setCallback(new MediaSession.Callback(){@Override public void onPlay(){resume();}@Override public void onPause(){pause();}@Override public void onStop(){stopSelf();}@Override public void onSeekTo(long p){seek(TimelineMath.clamp(p,duration));}@Override public void onSkipToNext(){step(1);}@Override public void onSkipToPrevious(){step(-1);}});session.setActive(true);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setAcceptsDelayedFocusGain(true).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(this::onFocusChange,handler).build();
        try{manager.registerAudioPlaybackCallback(usageWatch,handler);}catch(RuntimeException ignored){}
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,filter);checkHeadphones();manager.registerAudioDeviceCallback(devices,handler);}
    @Override public int onStartCommand(Intent i,int flags,int startId){if(i==null){stopSelf();return START_NOT_STICKY;}String action=i.getAction();if("play".equals(action)){startForeground(1,notification());if(BuildConfig.FULL){ArrayList<String> q=i.getStringArrayListExtra("queue");playQueue=q==null?new ArrayList<>():q;}load(i.getStringExtra("id"));}else if("stream".equals(action)){startForeground(1,notification());loadOnline(i);}else if("toggle".equals(action)){if(pausePending)resume();else if(playing||playWhenPrepared)pause();else resume();}else if("seek".equals(action))seek(i.getIntExtra("position",0));else if("back".equals(action))seek(TimelineMath.offset(duration,displayPosition(),-30000));else if("forward".equals(action))seek(TimelineMath.offset(duration,displayPosition(),30000));else if("next".equals(action))step(1);else if("previous".equals(action))step(-1);else if("volume".equals(action)&&BuildConfig.FULL){volumePercent=Math.max(0,Math.min(200,i.getIntExtra("position",100)));library.prefs.edit().putInt("volumePercent",volumePercent).apply();applyVolume();}else if("songSoundRefresh".equals(action)&&BuildConfig.FULL){sampleListening();listeningClock.reset();readSongSound();applyRate();applyVolume();applyRoom();update();}else if("effects".equals(action)){applyVolume();applyRoom();}else if("speed".equals(action)&&BuildConfig.FULL){sampleListening();listeningClock.reset();save();rate=Math.max(50,Math.min(200,i.getIntExtra("position",100)))/100f;library.prefs.edit().putInt("speedPercent",Math.round(rate*100)).apply();applyRate();update();}else if("repeat".equals(action)){repeatOne=i.getIntExtra("position",0)!=0;library.prefs.edit().putBoolean("repeatOne",repeatOne).apply();update();}else if("stop".equals(action))stopSelf();return START_NOT_STICKY;}
    void load(String id){if(id==null||!library.has(id)){error="Audio file is not saved";stopSelf();return;}save();stopListeningSample();boolean retained=retainOutgoing(id);release(retained);if(retained){final RelayPlayerBase old=fadeOutgoing;overlapIn=0;handler.postDelayed(()->{if(fadeOutgoing==old){endOverlap();applyVolume();}},4000+crossfadeSeconds()*1000L);}completed=false;online=false;onlineIntent=null;loading=true;playWhenPrepared=true;error="";currentId=id;loadSongSound();JSONObject row=library.get(id);title=row.optString("title","Audio");snapshot(0);duration=0;recordPlay(id);session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,row.optString("artist")).build());try{player=new RelayPlayer(this);applyOutput();player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);if(BuildConfig.FULL&&DeviceMusic.isDevice(id))player.setDataSource(this,DeviceMusic.uri(id));else player.setDataSource(library.audio(id).getAbsolutePath());player.setOnPreparedListener(p->{if(p!=player)return;ready=true;loading=false;audioSessionId=p.getAudioSessionId();applyVolume();duration=Math.max(0,p.getDuration());seekable=p.canSeek();double expected=row.optDouble("expectedDuration",row.optDouble("duration",0));if(expected>0&&duration>0&&duration/1000.0+OfflineValidation.tolerance(expected)<expected)error="This saved file is shorter than expected. If downloaded in Relay, use Repair / download complete song.";applyRoom();if(position>0&&position<duration)p.seekTo(position);else snapshot(0);if(playWhenPrepared)resume();else{update();schedulePlayback();}});player.setOnCompletionListener(p->{if(p!=player)return;stopListeningSample();completed=true;snapshot(0);playing=false;library.patch(currentId,"position",0);if(repeatOne){load(currentId);return;}if(BuildConfig.FULL&&advance(1))return;manager.abandonAudioFocusRequest(focus);stopSelf();});player.setOnSeekCompleteListener(p->{if(p==player&&ready&&!completed&&!seekMuting){snapshot(p.getCurrentPosition());update();}});player.setOnErrorListener((p,w,e)->{if(p!=player)return true;error="Android could not decode this audio ("+w+", "+e+")";stopSelf();return true;});prepareTrackLevel(id);update();}catch(Exception e){error=e.getMessage();stopSelf();}}
    private LocalAudioProxy proxy;
    void loadOnline(Intent i){
        ArrayList<String> supplied=i.getStringArrayListExtra("queue");
        if(supplied!=null){playQueue=supplied;i.removeExtra("queue");}
        else if(!currentId.equals(i.getStringExtra("id")))playQueue.clear();
        save();release();onlineIntent=new Intent(i);completed=false;online=true;loading=true;playWhenPrepared=true;error="";currentId=i.getStringExtra("id");loadSongSound();title=i.getStringExtra("title");onlineArtist=i.getStringExtra("artist");snapshot(0);duration=Math.max(0,i.getIntExtra("durationMs",0));seekable=false;
        try{
            String url=i.getStringExtra("url"),cookie=i.getStringExtra("cookie");boolean shared=i.getBooleanExtra("shared",false),direct=BuildConfig.FULL&&i.getBooleanExtra("direct",false);
            if(!direct)proxy=new LocalAudioProxy(url,i.getStringExtra("pin"),cookie,shared);
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,onlineArtist).build());
            player=new RelayPlayer(this);applyOutput();player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            if(direct){java.net.URI u=new java.net.URI(url);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null)throw new java.io.IOException("Invalid standalone stream URL");JSONObject h=new JSONObject(i.getStringExtra("headers"));Map<String,String> headers=new HashMap<>();Iterator<String> keys=h.keys();while(keys.hasNext()){String k=keys.next();headers.put(k,h.getString(k));}player.setDataSource(this,android.net.Uri.parse(url),headers);}else player.setDataSource(proxy.url());
            player.setOnPreparedListener(p->{if(p!=player)return;ready=true;loading=false;audioSessionId=p.getAudioSessionId();applyVolume();int actual=(shared||direct)?Math.max(0,p.getDuration()):0;seekable=actual>0&&p.canSeek();duration=actual>0?actual:Math.max(0,i.getIntExtra("durationMs",0));applyRoom();if(playWhenPrepared)resume();else{update();schedulePlayback();}});
            player.setOnCompletionListener(p->{if(p!=player)return;stopListeningSample();completed=true;playing=false;snapshot(0);if(repeatOne&&onlineIntent!=null){if(direct){restartDirect();return;}loadOnline(new Intent(onlineIntent));return;}if(BuildConfig.FULL&&advance(1))return;stopSelf();});
            player.setOnErrorListener((p,w,e)->{if(p!=player)return true;if(direct&&currentId.startsWith("yt-"))Standalone.invalidate(currentId.substring(3));error=proxy!=null&&!proxy.error.isEmpty()?proxy.error:"Online stream unavailable ("+w+", "+e+"). "+(direct?"Try updating the media engine or another track.":"Check PC connection or open original video.");stopSelf();return true;});
            player.setOnSeekCompleteListener(p->{if(p==player&&ready){snapshot(p.getCurrentPosition());update();}});
            RelayPlayerBase loadingPlayer=player;player.prepareAsync();update();handler.postDelayed(()->{if(player==loadingPlayer&&!ready&&online){error=direct?"Online connection timed out. Try another track.":"Online connection timed out. Check your PC.";stopSelf();}},90000);
        }catch(Exception e){error=e.getMessage();stopSelf();}
    }
    void restartDirect(){Intent next=new Intent(onlineIntent);String id=currentId;release();int generation=streamGeneration;loading=true;playWhenPrepared=true;completed=false;update();resolver.execute(()->{try{Standalone.invalidate(id.substring(3));JSONObject fresh=Standalone.resolve(this,id.substring(3));next.putExtra("url",fresh.getString("url")).putExtra("headers",fresh.getJSONObject("headers").toString());handler.post(()->{if(generation!=streamGeneration)return;boolean shouldPlay=playWhenPrepared;loadOnline(next);playWhenPrepared=shouldPlay;if(!shouldPlay)loading=false;});}catch(Exception e){handler.post(()->{if(generation!=streamGeneration)return;error="Could not reconnect for repeat. Try playing the track again.";stopSelf();});}});}
    void resume(){headphonePolicy.cancel();cancelInterruption();resetDuck();startPlayback(true);}
    private void startPlayback(boolean requestFocus){StudioDialog.stopActive();if(player==null){if(loading||onlineIntent!=null){playWhenPrepared=true;loading=true;}return;}if(!ready||levelPending){playWhenPrepared=true;loading=true;return;}playWhenPrepared=false;if(requestFocus){
            int result=manager.requestAudioFocus(focus);
            if(result==AudioManager.AUDIOFOCUS_REQUEST_DELAYED){interruption.change(-2,true);loading=true;update();schedulePlayback();return;}
            if(result!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){loading=false;error="Audio focus unavailable";update();schedulePlayback();return;}
        }
        loading=false;try{boolean wasPlaying=playing;pausePending=false;transportEpoch++;if(!wasPlaying){transportFade=0f;applyVolume();}snapshot(position);player.start();playing=true;if(fadeOutgoing!=null){transportFade=1f;beginOverlap();}else fadeTransport(1f,180,null);handler.removeCallbacks(crossfadeCheck);handler.postDelayed(crossfadeCheck,300);applyRate();handler.removeCallbacks(listeningTick);listeningClock.reset();sampleListening();handler.postDelayed(listeningTick,2000);update();schedulePlayback();}catch(Exception e){error=e.getMessage();}}
    private void resetDuck(){duckEpoch++;duckFactor=notificationActive?.25f:1f;applyVolume();}
    private void fadeDuck(float target){int epoch=++duckEpoch;final float start=duckFactor;final long at=android.os.SystemClock.elapsedRealtime();final long ms=target<start?32:240;handler.post(new Runnable(){public void run(){if(epoch!=duckEpoch)return;float fraction=Math.min(1f,(android.os.SystemClock.elapsedRealtime()-at)/(float)ms);duckFactor=start+(target-start)*fraction;applyVolume();if(fraction<1)handler.postDelayed(this,25);}});}
    private boolean notificationActive,compatPause;
    private int mediaCount;
    private void cancelInterruption(){
        compatPause=false;interruption.cancel();handler.removeCallbacks(checkOtherMedia);
    }
    // Only anonymous usage categories. Some apps play alerts without requesting focus.
    private final AudioManager.AudioPlaybackCallback usageWatch=new AudioManager.AudioPlaybackCallback(){
        @Override public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs){
            boolean alert=false;int media=0;
            for(AudioPlaybackConfiguration config:configs){
                int u=config.getAudioAttributes().getUsage();
                if(u==AudioAttributes.USAGE_NOTIFICATION || (u>=AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST && u<=AudioAttributes.USAGE_NOTIFICATION_EVENT))alert=true;
                if(u==AudioAttributes.USAGE_MEDIA || u==AudioAttributes.USAGE_GAME)media++;
            }
            if(notificationActive!=alert){
                notificationActive=alert;
                if(playing&&!pausePending)refreshDuck();
            }
            mediaCount=media;handler.removeCallbacks(checkOtherMedia);
            if((media>1&&playing&&fadeOutgoing==null)||(compatPause&&media==0))
                handler.postDelayed(checkOtherMedia,350);
        }
    };
    private final Runnable checkOtherMedia=()->{
        if(compatPause&&mediaCount==0&&interruption.waiting())onFocusChange(AudioManager.AUDIOFOCUS_GAIN);
        else if(mediaCount>1&&playing&&!pausePending&&fadeOutgoing==null&&ready&&player!=null&&player.isPlaying()
                &&!interruption.waiting()&&!interruption.ducked()){
            onFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);compatPause=interruption.waiting();
        }
    };
    private void refreshDuck(){fadeDuck(notificationActive||interruption.ducked()?.25f:1f);}
    private void onFocusChange(int f){
        if(f!=-3){compatPause=false;handler.removeCallbacks(checkOtherMedia);}
        if(f<0){endOverlap();applyVolume();}
        int action=interruption.change(f,(playing&&!pausePending)||playWhenPrepared);
        if(action==AudioInterruption.DUCK||action==AudioInterruption.UNDUCK)refreshDuck();
        else if(action==AudioInterruption.PAUSE){pauseInternal(true);resetDuck();}
        else if(action==AudioInterruption.STOP){headphonePolicy.cancel();pauseInternal(false);resetDuck();}
        else if(action==AudioInterruption.RESUME){
            resetDuck();
            if(!headphonePolicy.waiting()&&!completed&&!currentId.isEmpty())startPlayback(false);
            else schedulePlayback();
        }
    }
    private void fadeTransport(float target,long ms,Runnable done){final int epoch=++transportEpoch;final RelayPlayerBase source=player;final float start=transportFade;final long at=SystemClock.elapsedRealtime();handler.post(new Runnable(){public void run(){if(epoch!=transportEpoch||player!=source)return;float t=Math.min(1f,(SystemClock.elapsedRealtime()-at)/(float)ms);transportFade=start+(target-start)*(t*t*(3-2*t));applyVolume();if(t<1)handler.postDelayed(this,20);else if(done!=null)done.run();}});}
    private void softPause(boolean retainFocus){endOverlap();handler.removeCallbacks(crossfadeCheck);if(pausePending)return;if(!playing||!ready||player==null){pauseInternal(retainFocus);resetDuck();return;}pausePending=true;fadeTransport(0f,140,()->{pauseInternal(retainFocus);resetDuck();});}
    void pause(){headphonePolicy.cancel();cancelInterruption();softPause(false);}
    void pauseInternal(boolean retainFocus){endOverlap();handler.removeCallbacks(crossfadeCheck);transportEpoch++;pausePending=false;stopListeningSample();playWhenPrepared=false;loading=false;if(!ready||player==null){if(!retainFocus)manager.abandonAudioFocusRequest(focus);update();schedulePlayback();return;}try{player.pause();playing=false;save();}catch(Exception ignored){}transportFade=1f;applyVolume();if(!retainFocus)manager.abandonAudioFocusRequest(focus);update();schedulePlayback();}
    void seek(int p){endOverlap();applyVolume();if(!ready||player==null||!seekable||duration<=0)return;sampleListening();listeningClock.reset();final RelayPlayerBase target=player;final int requested=TimelineMath.offset(duration,p,0);final int epoch=++seekEpoch;seekMuting=true;snapshot(requested);applyVolume();handler.postDelayed(()->{if(player!=target||epoch!=seekEpoch)return;
        Runnable restore=()->{if(player==target&&epoch==seekEpoch&&seekMuting){seekMuting=false;applyVolume();save();update();}};
        try{target.setOnSeekCompleteListener(mp->restore.run());target.seekTo((long)requested,MediaPlayer.SEEK_CLOSEST);handler.postDelayed(()->{if(player==target&&epoch==seekEpoch&&seekMuting){error="Audio seek did not confirm; showing the actual position.";restore.run();}},3500);}catch(RuntimeException e){error="Unable to seek in this audio file";restore.run();}},30);}
    static ArrayList<String> queue520(){
        return activeService==null?new ArrayList<>():new ArrayList<>(activeService.playQueue);
    }
    static void setQueue520(ArrayList<String> queue){
        if(activeService!=null){activeService.playQueue=new ArrayList<>(queue);activeService.update();}
    }
    // Keep only the video ID in a queue. Resolve the expiring URL when the song is reached.
    static boolean hasNeighbour(int direction){
        PlaybackService service=activeService;
        if(service==null||currentId.isEmpty())return false;
        int pos=service.playQueue.indexOf(currentId);
        return pos>=0&&pos+direction>=0&&pos+direction<service.playQueue.size();
    }
    boolean advance(int d){
        int i=playQueue.indexOf(currentId);if(i<0)return false;
        for(int j=i+d;j>=0&&j<playQueue.size();j+=d){
            String id=playQueue.get(j);
            if(library.has(id)){load(id);return true;}
            if(BuildConfig.FULL&&library.prefs.getBoolean("onlineConsent",false)&&id.matches("yt-[A-Za-z0-9_-]{11}")&&library.get(id).has("youtubeId")&&CoverArt.connected(this)){
                resolveQueued(id);return true;
            }
        }
        return false;
    }
    private void resolveQueued(String id){
        save();release();final int ticket=streamGeneration;JSONObject row=library.get(id);
        currentId=id;online=true;onlineIntent=null;completed=false;loading=true;playWhenPrepared=true;
        title=row.optString("title","Online audio");onlineArtist=row.optString("artist");duration=TimelineMath.millis(row.optDouble("duration",0));snapshot(0);error="";update();
        resolver.execute(()->{
            try{
                JSONObject media=Standalone.resolve(this,id.substring(3));
                Intent next=new Intent(this,PlaybackService.class).setAction("stream").putExtra("id",id)
                    .putExtra("title",row.optString("title","Online audio")).putExtra("artist",row.optString("artist"))
                    .putExtra("url",media.getString("url")).putExtra("headers",media.getJSONObject("headers").toString())
                    .putExtra("direct",true).putExtra("durationMs",TimelineMath.millis(media.optDouble("duration",row.optDouble("duration",0))));
                handler.post(()->{
                    if(streamGeneration!=ticket||!id.equals(currentId))return;
                    boolean resume=playWhenPrepared;loadOnline(next);playWhenPrepared=resume;if(!resume)loading=false;
                    recordPlay(id);
                });
            }catch(Exception failure){handler.post(()->{
                if(streamGeneration!=ticket)return;
                error="Could not stream this queued song. Select another track.";loading=false;playWhenPrepared=false;update();schedulePlayback();
            });}
        });
    }
    void step(int d){if(online){if(playQueue.contains(currentId))advance(d);return;}if(BuildConfig.FULL&&!playQueue.isEmpty()){advance(d);return;}ArrayList<JSONObject> list=library.saved();for(int i=0;i<list.size();i++)if(list.get(i).optString("id").equals(currentId)){int j=i+d;if(j>=0&&j<list.size())load(list.get(j).optString("id"));return;}}
    void save(){if(ready&&player!=null&&!completed&&!seekMuting&&!currentId.isEmpty())try{snapshot(player.getCurrentPosition());if(!online)library.patch(currentId,"position",position/1000.0);}catch(Exception ignored){}}
    void loadSongSound(){if(BuildConfig.FULL){SongSound.enter(library.prefs,currentId);readSongSound();}}
    void readSongSound(){rate=Math.max(50,Math.min(200,library.prefs.getInt("speedPercent",100)))/100f;volumePercent=Math.max(0,Math.min(200,library.prefs.getInt("volumePercent",100)));}
    void applyRate(){if(!BuildConfig.FULL||!ready||player==null||!playing)return;try{player.setRate(rate,SpeedPolicy.pitch(rate,library.prefs.getInt("speedMode",0)));}catch(RuntimeException e){rate=1f;try{player.setRate(1f,1f);}catch(RuntimeException ignored){}error="Playback speed unsupported on this device";}}
    void applyVolume(){if(player==null||!ready)return;try{if(seekMuting){player.setVolume(0,0);return;}float target=volumePercent/100f*duckFactor*transportFade*overlapIn;if(fadeOutgoing!=null)target=Math.min(.7f,target);float v=Math.min(1f,target);player.setVolume(v,v);if(boost!=null)boost.setEnabled(false);if(BuildConfig.FULL&&target>1){int sessionId=player.getAudioSessionId();if(sessionId<=0)return;if(boost!=null&&boostSession!=sessionId){boost.release();boost=null;}if(boost==null){boost=new android.media.audiofx.LoudnessEnhancer(sessionId);boostSession=sessionId;}boost.setTargetGain((int)(2000*Math.log10(target)));boost.setEnabled(true);}}catch(RuntimeException e){if(volumePercent>100)error="Volume boost unavailable on this device";}}
    void applyRoom(){if(player==null)return;android.content.SharedPreferences p=library.prefs;
        float w=p.getBoolean("spatialOn",false)?Math.min(100,Math.max(0,p.getInt("spatialWidth",72)))/100f:0;
        float d=Math.min(100,Math.max(0,p.getInt("spatialDepth",55)))/100f;
        float turns=(p.getBoolean("spatialReverse",false)?-1f:1f)/Math.max(3,Math.min(30,p.getInt("spatialPeriod",10)));
        player.spatial(w,d,turns);
        if(!BuildConfig.FULL)return;
        if(fadeOutgoing!=null)fadeOutgoing.spatial(w,d,turns);
        player.setTrackEffects(library.prefs.getInt("reverbPercent",0)/100f,library.prefs.getBoolean("normalizeAudio",true)?trackGain:1f);}
    void prepareTrackLevel(String id){
        if(!BuildConfig.FULL||!library.prefs.getBoolean("normalizeAudio",true)){applyRoom();player.prepareAsync();return;}
        final RelayPlayerBase target=player;final java.io.File file=DeviceMusic.isDevice(id)?null:library.audio(id);final android.net.Uri uri=DeviceMusic.isDevice(id)?DeviceMusic.uri(id):null;
        final String key=file==null?null:"v1:"+id+":"+file.length()+":"+file.lastModified();
        final android.content.SharedPreferences cache=getSharedPreferences("track-level-v1",MODE_PRIVATE);
        if(key!=null&&cache.contains(key)){trackGain=cache.getFloat(key,1f);applyRoom();player.prepareAsync();return;}
        levelPending=true;loading=true;levelTask=levelWorker.submit(()->{float gain=TrackLevel.measure(this,file,uri);handler.post(()->{if(player!=target||!levelPending)return;if(key!=null&&gain!=1f)cache.edit().putFloat(key,gain).apply();finishTrackLevel(gain);});});
        handler.postDelayed(()->{if(player==target&&levelPending){if(levelTask!=null)levelTask.cancel(true);finishTrackLevel(1f);}},2600);
    }
    void finishTrackLevel(float gain){levelPending=false;trackGain=gain;applyRoom();try{player.prepareAsync();}catch(RuntimeException e){error="Unable to prepare audio";stopSelf();}}
    void release(){release(false);}
    void release(boolean retain){if(!retain)endOverlap();handler.removeCallbacks(crossfadeCheck);transportEpoch++;pausePending=false;transportFade=1f;resetDuck();stopListeningSample();if(listeningStats!=null)listeningStats.newSession();headphonePolicy.cancel();cancelInterruption();seekEpoch++;seekMuting=false;if(levelTask!=null){levelTask.cancel(true);levelTask=null;}levelPending=false;trackGain=1f;captureGeneration++;captureStatus="Waiting for decoded audio";seekable=false;streamGeneration++;audioSessionId=0;if(boost!=null){boost.release();boost=null;}handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);ready=false;playing=false;loading=false;playWhenPrepared=false;if(player!=null){player.release();player=null;}if(proxy!=null){proxy.close();proxy=null;}}
    PendingIntent action(String a,int code){return PendingIntent.getService(this,code,new Intent(this,PlaybackService.class).setAction(a),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private String notificationArtId="";private android.graphics.Bitmap notificationArt;private long notificationArtStamp=-1;
    String notificationArtist(){return online?onlineArtist:library.get(currentId).optString("artist","");}
    Notification notification(){PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);String artist=notificationArtist();Notification.Builder b=new Notification.Builder(this,CHANNEL).setContentTitle(title.isEmpty()?"Relay Music":title).setContentText(artist.isEmpty()?(online?"Online audio":"Offline audio"):artist).setSmallIcon(R.drawable.relay_notification).setColor(notificationArt==null?0xff9cefce:CoverArt.trackAccent(library,null,currentId)).setContentIntent(open).setVisibility(Notification.VISIBILITY_PUBLIC).setOnlyAlertOnce(true).setOngoing(playing).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"Previous",action("previous",1)).build()).addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",action("toggle",2)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"Next",action("next",3)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop",action("stop",4)).build()).setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2));if(notificationArt!=null&&notificationArtId.equals(currentId))b.setLargeIcon(notificationArt);return b.build();}
    void update(){session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS).setState(loading?PlaybackState.STATE_BUFFERING:playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position,playing?rate:0f).build());String id=currentId;long stamp=CoverArt.savedStamp(library,id);if(!notificationArtId.equals(id)||notificationArtStamp!=stamp){notificationArtId=id;notificationArtStamp=stamp;notificationArt=CoverArt.cachedForNotification(library,id);}MediaMetadata.Builder m=new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,notificationArtist()).putLong(MediaMetadata.METADATA_KEY_DURATION,duration);if(notificationArt!=null)m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,notificationArt);session.setMetadata(m.build());getSystemService(NotificationManager.class).notify(1,notification());}
    @Override public void onDestroy(){try{manager.unregisterAudioPlaybackCallback(usageWatch);}catch(RuntimeException ignored){}resolver.shutdownNow();levelWorker.shutdownNow();handler.removeCallbacks(routeCheck);save();handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);release();manager.abandonAudioFocusRequest(focus);manager.unregisterAudioDeviceCallback(devices);unregisterReceiver(noisy);session.release();stopForeground(STOP_FOREGROUND_REMOVE);currentId="";title="";position=duration=0;online=false;loading=false;if(activeService==this)activeService=null;super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
