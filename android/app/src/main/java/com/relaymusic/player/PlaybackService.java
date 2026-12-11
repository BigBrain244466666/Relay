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
    static volatile int position=0,duration=0,audioSessionId=0,volumePercent=100;static volatile boolean playing=false,online=false,loading=false;static volatile long positionTime=0;
    static int displayPosition(){long p=position;if(playing)p+=Math.max(0,SystemClock.elapsedRealtime()-positionTime);return (int)Math.max(0,duration>0?Math.min(duration,p):p);}
    private void snapshot(int p){position=p;positionTime=SystemClock.elapsedRealtime();}
    static final String CHANNEL="relay-playback";
    private MediaPlayer player;private android.media.audiofx.LoudnessEnhancer boost;private MediaSession session;private Library library;private AudioManager manager;private AudioFocusRequest focus;private boolean ready=false;private final Handler handler=new Handler(Looper.getMainLooper());private boolean completed=false;private String onlineArtist="";private boolean playWhenPrepared=false;private boolean repeatOne=false;private Intent onlineIntent;private int streamGeneration=0;private final java.util.concurrent.ExecutorService resolver=java.util.concurrent.Executors.newSingleThreadExecutor();
    // No frequent background polling. The UI and MediaSession extrapolate from the last sample.
    private final Runnable tick=new Runnable(){public void run(){if(!playing||!ready||player==null)return;save();handler.postDelayed(this,30000);}};
    private final Runnable idleStop=()->{if(!playing)stopSelf();};
    private void schedulePlayback(){handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);if(playing)handler.postDelayed(tick,30000);else handler.postDelayed(idleStop,300000);}
    // Both callbacks are event-driven; no Bluetooth scanning or extra permissions.
    private final BroadcastReceiver noisy=new BroadcastReceiver(){public void onReceive(Context c,Intent i){if(AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction()))pause();}};
    private static boolean isPersonalOutput(AudioDeviceInfo d){
        if(!d.isSink())return false;
        switch(d.getType()){
            case AudioDeviceInfo.TYPE_WIRED_HEADSET:
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_USB_HEADSET:
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_ACCESSORY:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
            case AudioDeviceInfo.TYPE_HEARING_AID:
                return true;
            default:return false;
        }
    }
    private final AudioDeviceCallback devices=new AudioDeviceCallback(){
        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed){
            if(!playing&&!playWhenPrepared)return;
            for(AudioDeviceInfo d:removed)if(isPersonalOutput(d)){pause();return;}
        }
    };
    @Override public void onCreate(){super.onCreate();library=new Library(this);repeatOne=library.prefs.getBoolean("repeatOne",false);volumePercent=BuildConfig.FULL?library.prefs.getInt("volumePercent",100):100;manager=(AudioManager)getSystemService(AUDIO_SERVICE);NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Music playback",NotificationManager.IMPORTANCE_LOW));session=new MediaSession(this,"RelayMusic");session.setCallback(new MediaSession.Callback(){@Override public void onPlay(){resume();}@Override public void onPause(){pause();}@Override public void onStop(){stopSelf();}@Override public void onSeekTo(long p){seek((int)p);}@Override public void onSkipToNext(){step(1);}@Override public void onSkipToPrevious(){step(-1);}});session.setActive(true);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()).setOnAudioFocusChangeListener(f->{if(f==AudioManager.AUDIOFOCUS_LOSS||f==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT||f==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)pause();}).build();
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(noisy,filter);manager.registerAudioDeviceCallback(devices,handler);}
    @Override public int onStartCommand(Intent i,int flags,int startId){if(i==null){stopSelf();return START_NOT_STICKY;}String action=i.getAction();if("play".equals(action)){startForeground(1,notification());load(i.getStringExtra("id"));}else if("stream".equals(action)){startForeground(1,notification());loadOnline(i);}else if("toggle".equals(action)){if(playing||playWhenPrepared)pause();else resume();}else if("seek".equals(action))seek(i.getIntExtra("position",0));else if("back".equals(action))seek(displayPosition()-30000);else if("forward".equals(action))seek(displayPosition()+30000);else if("next".equals(action))step(1);else if("previous".equals(action))step(-1);else if("volume".equals(action)&&BuildConfig.FULL){volumePercent=Math.max(0,Math.min(200,i.getIntExtra("position",100)));library.prefs.edit().putInt("volumePercent",volumePercent).apply();applyVolume();}else if("repeat".equals(action)){repeatOne=i.getIntExtra("position",0)!=0;library.prefs.edit().putBoolean("repeatOne",repeatOne).apply();update();}else if("stop".equals(action))stopSelf();return START_NOT_STICKY;}
    void load(String id){if(id==null||!library.has(id)){error="Audio file is not saved";stopSelf();return;}save();release();completed=false;online=false;onlineIntent=null;loading=true;playWhenPrepared=true;error="";currentId=id;JSONObject row=library.get(id);title=row.optString("title","Audio");snapshot((int)(row.optDouble("position",0)*1000));duration=0;library.patch(id,"used",System.currentTimeMillis());library.patch(id,"played",System.currentTimeMillis());session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,row.optString("artist")).build());try{player=new MediaPlayer();player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);player.setDataSource(library.audio(id).getAbsolutePath());player.setOnPreparedListener(p->{if(p!=player)return;ready=true;loading=false;audioSessionId=p.getAudioSessionId();applyVolume();duration=Math.max(0,p.getDuration());if(position>0&&position<duration)p.seekTo(position);else snapshot(0);if(playWhenPrepared)resume();else{update();schedulePlayback();}});player.setOnCompletionListener(p->{if(p!=player)return;completed=true;snapshot(0);playing=false;library.patch(currentId,"position",0);if(repeatOne){load(currentId);return;}manager.abandonAudioFocusRequest(focus);stopSelf();});player.setOnSeekCompleteListener(p->{if(ready&&!completed){snapshot(p.getCurrentPosition());update();}});player.setOnErrorListener((p,w,e)->{error="Android could not decode this audio ("+w+", "+e+")";stopSelf();return true;});player.prepareAsync();update();}catch(Exception e){error=e.getMessage();stopSelf();}}
    private LocalAudioProxy proxy;
    void loadOnline(Intent i){
        save();release();onlineIntent=new Intent(i);completed=false;online=true;loading=true;playWhenPrepared=true;error="";currentId=i.getStringExtra("id");title=i.getStringExtra("title");onlineArtist=i.getStringExtra("artist");snapshot(0);duration=0;
        try{
            String url=i.getStringExtra("url"),cookie=i.getStringExtra("cookie");boolean shared=i.getBooleanExtra("shared",false),direct=BuildConfig.FULL&&i.getBooleanExtra("direct",false);
            if(!direct)proxy=new LocalAudioProxy(url,i.getStringExtra("pin"),cookie,shared);
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,onlineArtist).build());
            player=new MediaPlayer();player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());player.setWakeMode(this,PowerManager.PARTIAL_WAKE_LOCK);
            if(direct){java.net.URI u=new java.net.URI(url);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null)throw new java.io.IOException("Invalid standalone stream URL");JSONObject h=new JSONObject(i.getStringExtra("headers"));Map<String,String> headers=new HashMap<>();Iterator<String> keys=h.keys();while(keys.hasNext()){String k=keys.next();headers.put(k,h.getString(k));}player.setDataSource(this,android.net.Uri.parse(url),headers);}else player.setDataSource(proxy.url());
            player.setOnPreparedListener(p->{if(p!=player)return;ready=true;loading=false;audioSessionId=p.getAudioSessionId();applyVolume();duration=(shared||direct)?Math.max(0,p.getDuration()):0;if(playWhenPrepared)resume();else{update();schedulePlayback();}});
            player.setOnCompletionListener(p->{if(p!=player)return;completed=true;playing=false;snapshot(0);if(repeatOne&&onlineIntent!=null){if(direct){restartDirect();return;}loadOnline(new Intent(onlineIntent));return;}stopSelf();});
            player.setOnErrorListener((p,w,e)->{error=proxy!=null&&!proxy.error.isEmpty()?proxy.error:"Online stream unavailable ("+w+", "+e+"). "+(direct?"Try updating the media engine or another track.":"Check PC connection or open original video.");stopSelf();return true;});
            player.setOnSeekCompleteListener(p->{if(p==player&&ready){snapshot(p.getCurrentPosition());update();}});
            MediaPlayer loadingPlayer=player;player.prepareAsync();update();handler.postDelayed(()->{if(player==loadingPlayer&&!ready&&online){error=direct?"Online connection timed out. Try another track.":"Online connection timed out. Check your PC.";stopSelf();}},90000);
        }catch(Exception e){error=e.getMessage();stopSelf();}
    }
    void restartDirect(){Intent next=new Intent(onlineIntent);String id=currentId;release();int generation=streamGeneration;loading=true;playWhenPrepared=true;completed=false;update();resolver.execute(()->{try{JSONObject fresh=Standalone.resolve(this,id.substring(3));next.putExtra("url",fresh.getString("url")).putExtra("headers",fresh.getJSONObject("headers").toString());handler.post(()->{if(generation!=streamGeneration)return;boolean shouldPlay=playWhenPrepared;loadOnline(next);playWhenPrepared=shouldPlay;if(!shouldPlay)loading=false;});}catch(Exception e){handler.post(()->{if(generation!=streamGeneration)return;error="Could not reconnect for repeat. Try playing the track again.";stopSelf();});}});}
    void resume(){if(player==null){if(loading||onlineIntent!=null){playWhenPrepared=true;loading=true;}return;}if(!ready){playWhenPrepared=true;loading=true;return;}playWhenPrepared=false;if(manager.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){error="Audio focus unavailable";schedulePlayback();return;}try{snapshot(position);player.start();playing=true;update();schedulePlayback();}catch(Exception e){error=e.getMessage();}}
    void pause(){playWhenPrepared=false;loading=false;if(!ready||player==null){schedulePlayback();return;}try{if(player.isPlaying())player.pause();playing=false;save();manager.abandonAudioFocusRequest(focus);update();schedulePlayback();}catch(Exception ignored){}}
    void seek(int p){if(!ready||player==null||duration<=0)return;snapshot(Math.max(0,Math.min(duration,p)));player.seekTo(position);if(!online)library.patch(currentId,"position",position/1000.0);update();}
    void step(int d){if(online)return;ArrayList<JSONObject> list=library.saved();for(int i=0;i<list.size();i++)if(list.get(i).optString("id").equals(currentId)){int j=i+d;if(j>=0&&j<list.size())load(list.get(j).optString("id"));return;}}
    void save(){if(ready&&player!=null&&!completed&&!currentId.isEmpty())try{snapshot(player.getCurrentPosition());if(!online)library.patch(currentId,"position",position/1000.0);}catch(Exception ignored){}}
    void applyVolume(){if(player==null||!ready)return;try{float v=Math.min(1f,volumePercent/100f);player.setVolume(v,v);if(boost!=null)boost.setEnabled(false);if(BuildConfig.FULL&&volumePercent>100){if(boost==null)boost=new android.media.audiofx.LoudnessEnhancer(player.getAudioSessionId());boost.setTargetGain((int)(2000*Math.log10(volumePercent/100.0)));boost.setEnabled(true);}}catch(RuntimeException e){if(volumePercent>100)error="Volume boost unavailable on this device";}}
    void release(){streamGeneration++;audioSessionId=0;if(boost!=null){boost.release();boost=null;}handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);ready=false;playing=false;loading=false;playWhenPrepared=false;if(player!=null){player.release();player=null;}if(proxy!=null){proxy.close();proxy=null;}}
    PendingIntent action(String a,int code){return PendingIntent.getService(this,code,new Intent(this,PlaybackService.class).setAction(a),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    Notification notification(){PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);return new Notification.Builder(this,CHANNEL).setContentTitle(title.isEmpty()?"Relay Music":title).setContentText((online?"Online audio • no file saved":"Offline audio")+(repeatOne?" • Repeat 1":"")).setSmallIcon(android.R.drawable.ic_media_play).setContentIntent(open).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(playing).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"Back 30s",action("back",1)).build()).addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",action("toggle",2)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next,"Forward 30s",action("forward",3)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop",action("stop",4)).build()).setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();}
    void update(){session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|PlaybackState.ACTION_SKIP_TO_PREVIOUS).setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position,playing?1f:0f).build());if(duration>0){JSONObject row=library.get(currentId);session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,(online?onlineArtist:row.optString("artist"))).putLong(MediaMetadata.METADATA_KEY_DURATION,duration).build());}getSystemService(NotificationManager.class).notify(1,notification());}
    @Override public void onDestroy(){resolver.shutdownNow();save();handler.removeCallbacks(tick);handler.removeCallbacks(idleStop);release();manager.abandonAudioFocusRequest(focus);manager.unregisterAudioDeviceCallback(devices);unregisterReceiver(noisy);session.release();stopForeground(STOP_FOREGROUND_REMOVE);currentId="";title="";position=duration=0;online=false;loading=false;super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
