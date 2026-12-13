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
    private RelayPlayerBase player;private boolean seekMuting=false;private int seekEpoch=0;private static PlaybackService activeService;
    static volatile int captureSampleRate=44100;static volatile String captureStatus="Waiting for decoded audio";static volatile long captureGeneration=0;
    static byte[] spectrumSample(){PlaybackService s=activeService;if(s==null||s.player==null||!playing||s.seekMuting)return null;PcmAnalysis.Frame f=s.player.frame();if(f==null){captureStatus="Waiting for decoded audio";return null;}captureSampleRate=f.hz;captureStatus="";return f.fft;}
    static void retrySpectrum(){captureStatus="Waiting for decoded audio";}
    private final java.util.concurrent.ExecutorService levelWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private java.util.concurrent.Future<?> levelTask;private float trackGain=1f;private boolean levelPending=false;
    private android.media.audiofx.LoudnessEnhancer boost;private int boostSession;private MediaSession session;private Library library;private AudioManager manager;private AudioFocusRequest focus;private boolean ready=false;private final Handler handler=new Handler(Looper.getMainLooper());private boolean completed=false;private String onlineArtist="";private boolean playWhenPrepared=false;private boolean repeatOne=false;private Intent onlineIntent;private ArrayList<String> playQueue=new ArrayList<>();private int streamGeneration=0;private final java.util.concurrent.ExecutorService resolver=java.util.concurrent.Executors.newSingleThreadExecutor();
    // No frequent background polling. The UI and MediaSession extrapolate from the last sample.
    private final Runnable tick=new Runnable(){public void run(){if(!playing||!ready||player==null)return;save();handler.postDelayed(this,30000);}};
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
        else if(action==HeadphonePolicy.RESUME){if(!completed&&!currentId.isEmpty()&&!interruption.waiting())resume();}
    }
    private void scheduleRouteCheck(){handler.removeCallbacks(routeCheck);handler.postDelayed(routeCheck,250);}
    private final BroadcastReceiver noisy=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())){checkHeadphones();scheduleRouteCheck();}}};
    private final AudioDeviceCallback devices=new AudioDeviceCallback(){
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added){if(BuildConfig.FULL&&ready)retrySpectrum();scheduleRouteCheck();}
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed){if(BuildConfig.FULL&&ready)retrySpectrum();checkHeadphones();scheduleRouteCheck();}
    };
    @Override public void onCreate(){super.onCreate();activeService=this;library=new Library(this);repeatOne=library.prefs.getBoolean("repeatOne",false);rate=BuildConfig.FULL?Math.max(50,Math.min(200,library.prefs.getInt("speedPercent",100)))/100f:1f;volumePercent=BuildConfig.FULL?library.prefs.getInt("volumePercent",100):100;manager=(AudioManager)getSystemService(AUDIO_SERVICE);NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Music playback",NotificationManager.IMPORTANCE_LOW));session=new MediaSession(this,"RelayMusic");session.setCallback(new MediaSession.Callback(){@Override public void onPlay(){resume();}@Override public void onPause(){pause();}@Override public void onStop(){stopSelf();}@Override public void onSeekTo(long p){seek(TimelineMath.clamp(p,duration));}@Override public void onSkipToNext(){step(1);}@Override public void onSkipToPrevious(){step(-1);}});session.setActive(true);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(this::onFocusChange,handler).build();
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,filter);checkHeadphones();manager.registerAudioDeviceCallback(devices,handler);}
    @Override public int onStartCommand(Intent i,int flags,int startId){if(i==null){stopSelf();return START_NOT_STICKY;}String action=i.getAction();if("play".equals(action)){startForeground(1,notification());if(BuildConfig.FULL){ArrayList<String> q=i.getStringArrayListExtra("queue");playQueue=q==null?new ArrayList<>():q;}load(i.getStringExtra("id"));}else if("stream".equals(action)){startForeground(1,notification());loadOnline(i);}else if("toggle".equals(action)){if(playing||playWhenPrepared)pause();else resume();}else if("seek".equals(action))seek(i.getIntExtra("position",0));else if("back".equals(action))seek(TimelineMath.offset(duration,displayPosition(),-30000));else if("forward".equals(action))seek(TimelineMath.offset(duration,displayPosition(),30000));else if("next".equals(action))step(1);else if("previous".equals(action))step(-1);else if("volume".equals(action)&&BuildConfig.FULL){volumePercent=Math.max(0,Math.min(200,i.getIntExtra("position",100)));library.prefs.edit().putInt("volumePercent",volumePercent).apply();applyVolume();}else if("effects".equals(action)&&BuildConfig.FULL){applyVolume();applyRoom();}else if("speed".equals(action)&&BuildConfig.FULL){save();rate=Math.max(50,Math.min(200,i.getIntExtra("position",100)))/100f;library.prefs.edit().putInt("speedPercent",Math.round(rate*100)).apply();applyRate();update();}else if("repeat".equals(action)){repeatOne=i.getIntExtra("position",0)!=0;library.prefs.edit().putBoolean("repeatOne",repeatOne).apply();update();}else if("stop".equals(action))stopSelf();return START_NOT_STICKY;}
    void load(String id){if(id==null||!library.has(id)){error="Audio file is not saved";stopSelf();return;}save();release();completed=false;online=false;onlineIntent=null;loading=true;playWhenPrepared=true;error="";currentId=id;JSONObject row=library.get(id);title=row.optString("title","Audio");snapshot(0);duration=0;library.patch(id,"used",System.currentTimeMillis());library.patch(id,"played",System.currentTimeMillis());session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,row.optString("artist")).build());try{player=new RelayPlayer(this);player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);if(BuildConfig.FULL&&DeviceMusic.isDevice(id))player.setDataSource(this,DeviceMusic.uri(id));else player.setDataSource(library.audio(id).getAbsolutePath());player.setOnPreparedListener(p->{if(p!=player)return;ready=true;loading=false;audioSessionId=p.getAudioSessionId();applyVolume();duration=Math.max(0,p.getDuration());seekable=p.canSeek();double expected=row.optDouble("expectedDuration",row.optDouble("duration",0));if(expected>0&&duration>0&&duration/1000.0+OfflineValidation.tolerance(expected)<expected)error="This saved file is shorter than expected. If downloaded in Relay, use Repair / download complete song.";applyRoom();if(position>0&&position<duration)p.seekTo(position);else snapshot(0);if(playWhenPrepared)resume();else{update();schedulePlayback();}});player.setOnCompletionListener(p->{if(p!=player)return;completed=true;snapshot(0);playing=false;library.patch(currentId,"position",0);if(repeatOne){load(currentId);return;}if(BuildConfig.FULL&&advance(1))return;manager.abandonAudioFocusRequest(focus);stopSelf();});player.setOnSeekCompleteListener(p->{if(p==player&&ready&&!completed&&!seekMuting){snapshot(p.getCurrentPosition());update();}});player.setOnErrorListener((p,w,e)->{error="Android could not decode this audio ("+w+", "+e+")";stopSelf();return true;});prepareTrackLevel(id);update();}catch(Exception e){error=e.getMessage();stopSelf();}}
    private LocalAudioProxy proxy;
    void loadOnline(Intent i){
        save();release();onlineIntent=new Intent(i);completed=false;online=true;loading=true;playWhenPrepared=true;error="";currentId=i.getStringExtra("id");title=i.getStringExtra("title");onlineArtist=i.getStringExtra("artist");snapshot(0);duration=Math.max(0,i.getIntExtra("durationMs",0));seekable=false;
        try{
            String url=i.getStringExtra("url"),cookie=i.getStringExtra("cookie");boolean shared=i.getBooleanExtra("shared",false),direct=BuildConfig.FULL&&i.getBooleanExtra("direct",false);
            if(!direct)proxy=new LocalAudioProxy(url,i.getStringExtra("pin"),cookie,shared);
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,onlineArtist).build());
            player=new RelayPlayer(this);player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            if(direct){java.net.URI u=new java.net.URI(url);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null)throw new java.io.IOException("Invalid standalone stream URL");JSONObject h=new JSONObject(i.getStringExtra("headers"));Map<String,String> headers=new HashMap<>();Iterator<String> keys=h.keys();while(keys.hasNext()){String k=keys.next();headers.put(k,h.getString(k));}player.setDataSource(this,android.net.Uri.parse(url),headers);}else player.setDataSource(proxy.url());
            player.setOnPreparedListener(p->{if(p!=player)return;ready=true;loading=false;audioSessionId=p.getAudioSessionId();applyVolume();int actual=(shared||direct)?Math.max(0,p.getDuration()):0;seekable=actual>0&&p.canSeek();duration=actual>0?actual:Math.max(0,i.getIntExtra("durationMs",0));applyRoom();if(playWhenPrepared)resume();else{update();schedulePlayback();}});
            player.setOnCompletionListener(p->{if(p!=player)return;completed=true;playing=false;snapshot(0);if(repeatOne&&onlineIntent!=null){if(direct){restartDirect();return;}loadOnline(new Intent(onlineIntent));return;}stopSelf();});
            player.setOnErrorListener((p,w,e)->{if(p!=player)return true;if(direct&&currentId.startsWith("yt-"))Standalone.invalidate(currentId.substring(3));error=proxy!=null&&!proxy.error.isEmpty()?proxy.error:"Online stream unavailable ("+w+", "+e+"). "+(direct?"Try updating the media engine or another track.":"Check PC connection or open original video.");stopSelf();return true;});
            player.setOnSeekCompleteListener(p->{if(p==player&&ready){snapshot(p.getCurrentPosition());update();}});
            RelayPlayerBase loadingPlayer=player;player.prepareAsync();update();handler.postDelayed(()->{if(player==loadingPlayer&&!ready&&online){error=direct?"Online connection timed out. Try another track.":"Online connection timed out. Check your PC.";stopSelf();}},90000);
        }catch(Exception e){error=e.getMessage();stopSelf();}
    }
    void restartDirect(){Intent next=new Intent(onlineIntent);String id=currentId;release();int generation=streamGeneration;loading=true;playWhenPrepared=true;completed=false;update();resolver.execute(()->{try{Standalone.invalidate(id.substring(3));JSONObject fresh=Standalone.resolve(this,id.substring(3));next.putExtra("url",fresh.getString("url")).putExtra("headers",fresh.getJSONObject("headers").toString());handler.post(()->{if(generation!=streamGeneration)return;boolean shouldPlay=playWhenPrepared;loadOnline(next);playWhenPrepared=shouldPlay;if(!shouldPlay)loading=false;});}catch(Exception e){handler.post(()->{if(generation!=streamGeneration)return;error="Could not reconnect for repeat. Try playing the track again.";stopSelf();});}});}
    void resume(){headphonePolicy.cancel();interruption.cancel();startPlayback(true);}
    private void startPlayback(boolean requestFocus){if(player==null){if(loading||onlineIntent!=null){playWhenPrepared=true;loading=true;}return;}if(!ready||levelPending){playWhenPrepared=true;loading=true;return;}playWhenPrepared=false;if(requestFocus&&manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){error="Audio focus unavailable";schedulePlayback();return;}try{snapshot(position);player.start();playing=true;applyRate();update();schedulePlayback();}catch(Exception e){error=e.getMessage();}}
    private void onFocusChange(int f){
        int action=interruption.change(f,playing||playWhenPrepared);
        if(action==AudioInterruption.PAUSE){pauseInternal(true);}
        else if(action==AudioInterruption.STOP){headphonePolicy.cancel();pauseInternal(false);}
        else if(action==AudioInterruption.RESUME){if(!headphonePolicy.waiting()&&!completed&&!currentId.isEmpty())startPlayback(false);else schedulePlayback();}
    }
    void pause(){headphonePolicy.cancel();interruption.cancel();pauseInternal(false);}
    void pauseInternal(boolean retainFocus){playWhenPrepared=false;loading=false;if(!ready||player==null){if(!retainFocus)manager.abandonAudioFocusRequest(focus);update();schedulePlayback();return;}try{player.pause();playing=false;save();}catch(Exception ignored){}if(!retainFocus)manager.abandonAudioFocusRequest(focus);update();schedulePlayback();}
    void seek(int p){if(!ready||player==null||!seekable||duration<=0)return;final RelayPlayerBase target=player;final int requested=TimelineMath.offset(duration,p,0);final int epoch=++seekEpoch;seekMuting=true;snapshot(requested);applyVolume();handler.postDelayed(()->{if(player!=target||epoch!=seekEpoch)return;
        Runnable restore=()->{if(player==target&&epoch==seekEpoch&&seekMuting){seekMuting=false;applyVolume();save();update();}};
        try{target.setOnSeekCompleteListener(mp->restore.run());target.seekTo((long)requested,MediaPlayer.SEEK_CLOSEST);handler.postDelayed(()->{if(player==target&&epoch==seekEpoch&&seekMuting){error="Audio seek did not confirm; showing the actual position.";restore.run();}},3500);}catch(RuntimeException e){error="Unable to seek in this audio file";restore.run();}},30);}
    boolean advance(int d){int i=playQueue.indexOf(currentId);if(i<0)return false;for(int j=i+d;j>=0&&j<playQueue.size();j+=d)if(library.has(playQueue.get(j))){load(playQueue.get(j));return true;}return false;}
    void step(int d){if(online)return;if(BuildConfig.FULL&&!playQueue.isEmpty()){advance(d);return;}ArrayList<JSONObject> list=library.saved();for(int i=0;i<list.size();i++)if(list.get(i).optString("id").equals(currentId)){int j=i+d;if(j>=0&&j<list.size())load(list.get(j).optString("id"));return;}}
    void save(){if(ready&&player!=null&&!completed&&!seekMuting&&!currentId.isEmpty())try{snapshot(player.getCurrentPosition());if(!online)library.patch(currentId,"position",position/1000.0);}catch(Exception ignored){}}
    void applyRate(){if(!BuildConfig.FULL||!ready||player==null||!playing)return;try{player.setRate(rate,SpeedPolicy.pitch(rate,library.prefs.getInt("speedMode",0)));}catch(RuntimeException e){rate=1f;try{player.setRate(1f,1f);}catch(RuntimeException ignored){}error="Playback speed unsupported on this device";}}
    void applyVolume(){if(player==null||!ready)return;try{if(seekMuting){player.setVolume(0,0);return;}float target=volumePercent/100f;float v=Math.min(1f,target);player.setVolume(v,v);if(boost!=null)boost.setEnabled(false);if(BuildConfig.FULL&&target>1){int sessionId=player.getAudioSessionId();if(sessionId<=0)return;if(boost!=null&&boostSession!=sessionId){boost.release();boost=null;}if(boost==null){boost=new android.media.audiofx.LoudnessEnhancer(sessionId);boostSession=sessionId;}boost.setTargetGain((int)(2000*Math.log10(target)));boost.setEnabled(true);}}catch(RuntimeException e){if(volumePercent>100)error="Volume boost unavailable on this device";}}
    void applyRoom(){if(!BuildConfig.FULL||player==null)return;player.setTrackEffects(library.prefs.getInt("reverbPercent",0)/100f,library.prefs.getBoolean("normalizeAudio",true)?trackGain:1f);}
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
    void release(){headphonePolicy.cancel();interruption.cancel();seekEpoch++;seekMuting=false;if(levelTask!=null){levelTask.cancel(true);levelTask=null;}levelPending=false;trackGain=1f;captureGeneration++;captureStatus="Waiting for decoded audio";seekable=false;streamGeneration++;audioSessionId=0;if(boost!=null){boost.release();boost=null;}handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);ready=false;playing=false;loading=false;playWhenPrepared=false;if(player!=null){player.release();player=null;}if(proxy!=null){proxy.close();proxy=null;}}
    PendingIntent action(String a,int code){return PendingIntent.getService(this,code,new Intent(this,PlaybackService.class).setAction(a),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    Notification notification(){PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);return new Notification.Builder(this,CHANNEL).setContentTitle(title.isEmpty()?"Relay Music":title).setContentText((online?"Online audio • no file saved":"Offline audio")+(repeatOne?" • Repeat 1":"")).setSmallIcon(android.R.drawable.ic_media_play).setContentIntent(open).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(playing).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"Back 30s",action("back",1)).build()).addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",action("toggle",2)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"Forward 30s",action("forward",3)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop",action("stop",4)).build()).setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();}
    void update(){session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS).setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position,playing?rate:0f).build());if(duration>0){JSONObject row=library.get(currentId);session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,(online?onlineArtist:row.optString("artist"))).putLong(MediaMetadata.METADATA_KEY_DURATION,duration).build());}getSystemService(NotificationManager.class).notify(1,notification());}
    @Override public void onDestroy(){resolver.shutdownNow();levelWorker.shutdownNow();handler.removeCallbacks(routeCheck);save();handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);release();manager.abandonAudioFocusRequest(focus);manager.unregisterAudioDeviceCallback(devices);unregisterReceiver(noisy);session.release();stopForeground(STOP_FOREGROUND_REMOVE);currentId="";title="";position=duration=0;online=false;loading=false;if(activeService==this)activeService=null;super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
