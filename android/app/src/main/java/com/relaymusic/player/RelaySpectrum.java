package com.relaymusic.player;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.media.audiofx.Visualizer;
import android.os.*;
import android.view.View;
import java.util.concurrent.*;

/** Optional Full-edition spectrum; only reads the current player's audio session. */
final class RelaySpectrum extends View {
    private final Library lib;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService artwork=Executors.newSingleThreadExecutor();
    private final float[] levels=new float[48];
    private Visualizer fx; private int session=-1,accent=0xff9cefce; private boolean active=false;
    private Bitmap cover; private String id=""; private float pulse=0,baseline=0,bassMin=-1,bassMax=-1,previous=0,trebleMin=-1,trebleMax=-1,treble=0; private volatile boolean disposed=false;
    RelaySpectrum(Context c,Library library){super(c);lib=library;setContentDescription("Now playing audio spectrum");}
    private final Runnable frame=new Runnable(){public void run(){if(!active)return;int sid=PlaybackService.audioSessionId;if(sid!=session){releaseEffect();session=sid;if(sid>0&&getContext().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED){try{fx=new Visualizer(sid);fx.setCaptureSize(Visualizer.getCaptureSizeRange()[1]);fx.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);fx.setEnabled(true);}catch(RuntimeException e){releaseEffect();}}}String next=PlaybackService.currentId;if(!id.equals(next)){id=next;bassMin=bassMax=trebleMin=trebleMax=-1;pulse=baseline=previous=treble=0;java.util.Arrays.fill(levels,0);loadArt(next);}if(PlaybackService.playing&&fx!=null){try{byte[] data=new byte[fx.getCaptureSize()];if(fx.getFft(data)==Visualizer.SUCCESS){float bass=0,high=0;for(int i=0;i<levels.length;i++){int bin=1+(int)(Math.pow((double)i/(levels.length-1),2)*(data.length/2-2));float mag=(float)Math.hypot(data[2*bin],data[2*bin+1])/127f;levels[i]=.66f*levels[i]+.34f*Math.min(1f,mag);if(i<7)bass+=mag/7f;if(i>=20&&i<36)high+=mag/16f;}if(bassMin<0){bassMin=bassMax=bass;}bassMin=bass<bassMin?bass:bassMin+(bass-bassMin)*.003f;bassMax=bass>bassMax?bass:bassMax+(bass-bassMax)*.001f;float range=bassMax-bassMin;float relative=Math.max(0,Math.min(1,(bass-bassMin)/Math.max(.075f,range)));if(trebleMin<0){trebleMin=trebleMax=high;}trebleMin=Math.min(high,trebleMin+(high-trebleMin)*.006f);trebleMax=Math.max(high,trebleMax+(high-trebleMax)*.001f);treble=Math.max(0,Math.min(1,(high-trebleMin)/Math.max(.05f,trebleMax-trebleMin)));baseline=.97f*baseline+.03f*relative;float hit=Math.max(0,Math.max(relative-baseline-.035f,relative-previous-.025f));previous=relative;pulse=Math.max(pulse*.83f,Math.min(.88f,hit*1.4f+relative*.22f+treble*.11f));}}catch(RuntimeException e){releaseEffect();}}else{for(int i=0;i<levels.length;i++)levels[i]*=.7f;pulse*=.7f;treble*=.7f;}invalidate();ui.postDelayed(this,33);}};
    private void loadArt(String track){cover=null;accent=0xff9cefce;if(track.isEmpty())return;artwork.execute(()->{Bitmap b=CoverArt.loadFor(lib,track);ui.post(()->{if(!disposed&&track.equals(id)){cover=b;if(b!=null){int c=b.getPixel(b.getWidth()/2,b.getHeight()/2);accent=Color.rgb((int)(Color.red(c)*.67+84),(int)(Color.green(c)*.67+84),(int)(Color.blue(c)*.67+84));}invalidate();}});});}
    void start(){if(active||disposed)return;active=true;session=-1;ui.post(frame);}
    private void releaseEffect(){if(fx!=null){try{fx.release();}catch(RuntimeException ignored){}fx=null;}}
    void stop(){active=false;ui.removeCallbacks(frame);releaseEffect();session=-1;}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    void dispose(){disposed=true;stop();artwork.shutdownNow();}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;float x=w/2,y=h*.43f,r=Math.min(w,h)*.17f*(1+.12f*pulse);c.drawColor(0xff111923);p.setShader(new RadialGradient(x,y,r*3.2f,new int[]{Color.argb((int)(65+165*pulse),Color.red(accent),Color.green(accent),Color.blue(accent)),0x00111923},null,Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);p.setColor(accent);p.setStrokeWidth(Math.max(2,r*.025f));p.setStrokeCap(Paint.Cap.ROUND);for(int i=0;i<96;i++){double t=i*Math.PI/48;float a=r*1.18f,z=a+r*(.04f+.65f*levels[i<48?i:95-i]+.38f*pulse+.25f*treble*(i<48?i:95-i)/47f);c.drawLine(x+(float)Math.cos(t)*a,y+(float)Math.sin(t)*a,x+(float)Math.cos(t)*z,y+(float)Math.sin(t)*z,p);}p.setColor(0xff24373e);c.drawCircle(x,y,r,p);if(cover!=null){c.save();Path path=new Path();path.addCircle(x,y,r,Path.Direction.CW);c.clipPath(path);int side=Math.min(cover.getWidth(),cover.getHeight());int left=(cover.getWidth()-side)/2,top=(cover.getHeight()-side)/2;c.drawBitmap(cover,new Rect(left,top,left+side,top+side),new RectF(x-r,y-r,x+r,y+r),p);c.restore();}else{p.setColor(accent);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(r*.8f);c.drawText("♫",x,y+r*.25f,p);}p.setColor(0xffedf7f4);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(Math.max(12,Math.min(20,w/20)));String title=PlaybackService.title.isEmpty()?"Nothing playing":PlaybackService.title;CharSequence t=android.text.TextUtils.ellipsize(title,new android.text.TextPaint(p),w*.88f,android.text.TextUtils.TruncateAt.END);c.drawText(t.toString(),x,h*.94f,p);}
}
