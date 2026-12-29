package com.relaymusic.player;
import android.app.*;
import android.content.*;
import android.os.*;
import android.content.pm.ServiceInfo;

/** Each process hosts its own notification and wake lock for one active job. */
public class AudioWork extends Service {
    public static class Stems extends AudioWork {}
    static volatile AudioWork current;
    private PowerManager.WakeLock lock;
    private Notification.Builder note;
    private long last;
    private int id;
    static void begin(Context c,boolean stems){
        try{c.startForegroundService(new Intent(c,stems?Stems.class:AudioWork.class));}
        catch(RuntimeException e){android.widget.Toast.makeText(c,"Keep Relay open for this job",0).show();}
    }
    static void finish(Context c,boolean stems){c.stopService(new Intent(c,stems?Stems.class:AudioWork.class));}
    public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int start){
        if(current==this)return START_NOT_STICKY;
        boolean split=this instanceof Stems;id=split?514:515;
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("audio_work","Audio processing",NotificationManager.IMPORTANCE_LOW));
        Intent open=getPackageManager().getLaunchIntentForPackage(getPackageName());
        note=new Notification.Builder(this,"audio_work").setSmallIcon(R.drawable.relay_notification)
            .setContentTitle(split?"Separating audio":"Generating lyrics").setOnlyAlertOnce(true).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this,id,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
            .setProgress(100,0,true);
        if(Build.VERSION.SDK_INT>=29)startForeground(id,note.build(),Build.VERSION.SDK_INT>=35?
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING:ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(id,note.build());
        lock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Relay:audioWork");
        lock.acquire(6*60*60*1000L);
        current=this;return START_NOT_STICKY;
    }
    static void report(String message,int pct){
        AudioWork active=current;
        if(active==null||SystemClock.elapsedRealtime()-active.last<1100&&pct!=100)return;
        active.last=SystemClock.elapsedRealtime();
        try{active.getSystemService(NotificationManager.class).notify(active.id,active.note.setContentText(message)
            .setProgress(100,Math.max(0,pct),pct<0).build());}catch(RuntimeException ignored){}
    }
    @Override public void onTimeout(int start,int type){stopSelf();}
    @Override public void onDestroy(){current=null;if(lock!=null&&lock.isHeld())lock.release();super.onDestroy();}
}
