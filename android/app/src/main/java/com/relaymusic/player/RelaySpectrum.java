package com.relaymusic.player;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.os.*;
import android.view.View;
import java.util.concurrent.*;

/** Optional Full-edition spectrum; only reads the current player's audio session. */
final class RelaySpectrum extends View {
    private final Library lib;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService artwork=Executors.newSingleThreadExecutor();
    private final float[] levels=new float[512],targets=new float[512],filtered=new float[512];
    private final SpectrumSignal.SectionRange bassSection=new SpectrumSignal.SectionRange();private final SpectrumSignal.SectionRange[] haloRanges=new SpectrumSignal.SectionRange[512];
    private final VisualPacing pacing=new VisualPacing();private long lastFrameNs,lastLight,lastDrawNs;private int quality=60;private boolean wasPlaying;
    private byte[] previousData;private float bassTarget,highTarget,midTarget,rawMotion,otherMotion;
    private final Rect coverRect=new Rect();private final android.text.TextPaint statusPaint=new android.text.TextPaint();
    private RadialGradient glowShader,fillShader;private LinearGradient coreShader;private int shaderAccent,shaderW,shaderH;private final float[] sin=new float[257],cos=new float[257];
    private void cacheShaders(float x,float y,float size){if(glowShader!=null&&shaderAccent==accent&&shaderW==getWidth()&&shaderH==getHeight())return;shaderAccent=accent;shaderW=getWidth();shaderH=getHeight();glowShader=new RadialGradient(x,y,size*.49f,new int[]{tint(0,255),tint(0,85),tint(0,0)},new float[]{0,.35f,1},Shader.TileMode.CLAMP);fillShader=new RadialGradient(x,y,size*.44f,new int[]{tint(0,0),tint(-16,0),tint(25,66),tint(44,4)},new float[]{0,.48f,.82f,1},Shader.TileMode.CLAMP);coreShader=new LinearGradient(x-size*.4f,y-size*.4f,x+size*.4f,y+size*.4f,new int[]{tint(-32,190),tint(0,210),tint(44,190)},null,Shader.TileMode.CLAMP);}

    private long generation=-1; private int accent=0xff9cefce; private boolean active=false;
    private Bitmap cover; private String id="";private long artStamp=0,nextArtCheck=0; private float pulse=0,baseline=0,bassMin=-1,bassMax=-1,previous=0,trebleMin=-1,trebleMax=-1,treble=0; private volatile boolean disposed=false;
    private final HeavyBeatMotion heavyMotion=new HeavyBeatMotion();private long motionAt=0;private float previousAbsoluteBass=0;private float mid=0,phase=0,beat=0,haloBass=0; private long lastHit=-10000; private final long[] waves={-10000,-10000,-10000,-10000}; private int waveIndex=0;
    private final Path ribbon=new Path(),clip=new Path();private final float[] radii=new float[256],widthFactors=new float[256];private final RectF oval=new RectF();private final float[] hsv=new float[3];private Runnable lightChanged;
    float intensity(){return Math.max(.5f,Math.min(2f,lib.prefs.getInt("visualIntensity",135)/100f));}
    boolean reduced(){return lib.prefs.getBoolean("reduceMotion",false)||!android.animation.ValueAnimator.areAnimatorsEnabled();}
    static final String[] STYLES={"Liquid Halo","Classic Lines","Line Wave","Speaker","Mirror EQ","Orbit"};
    static int style(Library l){return Math.max(0,Math.min(STYLES.length-1,l.prefs.getInt("spectrumStyle",l.prefs.getBoolean("calmVisualizer",false)?1:0)));}
    boolean calm(){return style(lib)!=0||reduced();}
    void setStyle(int mode){
        resetRave();previousData=null;java.util.Arrays.fill(levels,0);java.util.Arrays.fill(targets,0);
        lib.prefs.edit().putInt("spectrumStyle",mode).putBoolean("calmVisualizer",mode==1).apply();
        invalidate();if(lightChanged!=null)lightChanged.run();
    }
    final float[] lines=new float[96*4],directions=new float[192];
    {for(int i=0;i<96;i++){double a=i*Math.PI/48-Math.PI/2;directions[i*2]=(float)Math.cos(a);directions[i*2+1]=(float)Math.sin(a);}}
    private float band(int k,float gain){return band(k,gain,false);}
    private float band(int k,float gain,boolean orbit){
        int a=1+k*k*340/2304,end=1+(k+1)*(k+1)*340/2304;float v=levels[a];
        for(int i=a+1;i<end;i++)v=Math.max(v,levels[i]);
        if(orbit)return SpectrumSignal.clamp((v-.19f)*(.94f+.011f*k)*gain);
        return Math.min(1,Math.max(0,v-.07f)*(1.23f+k*.011f)*gain);
    }
    private void drawBands(Canvas c,float x,float y,float size){
        int mode=style(lib);float gain=intensity(),strength=reduced()?.42f:1,hit=Math.min(1,pulse*intensity())*strength;
        p.setStyle(Paint.Style.STROKE);p.setColor(tint(0,238));p.setStrokeWidth(Math.max(2,size*.008f));
        if(mode==5){
            float inner=size*(.247f+hit*.014f);
            glow(c,x,y,size*.49f,0,78+(int)(hit*95));
            ring(c,x,y,inner-size*.006f,tint(0,190),size*.004f);
            for(int i=0;i<96;i++){
                int k=i%48;
                float level=band(k,gain,true),near=(band((k+47)%48,gain,true)+band((k+1)%48,gain,true))*.5f;
                float peak=SpectrumSignal.clamp((level-.42f)*1.8f+Math.max(0,level-near)*.8f);
                float length=.013f+strength*(.026f*level+.106f*peak*peak)+hit*(.015f+.064f*peak);
                float end=inner+size*length,dx=directions[2*i],dy=directions[2*i+1];
                int j=i*4;lines[j]=x+inner*dx;lines[j+1]=y+inner*dy;lines[j+2]=x+end*dx;lines[j+3]=y+end*dy;
            }
            p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setColor(tint(0,60));p.setStrokeWidth(size*.016f);c.drawLines(lines,p);
            p.setColor(tint(0,255));p.setStrokeWidth(Math.max(1.5f,size*.008f));c.drawLines(lines,p);
            p.setColor(0xafffffff);p.setStrokeWidth(Math.max(1,size*.003f));c.drawLines(lines,p);return;
        }
        if(mode==3){
            float radius=size*(.319f+hit*.091f);
            ring(c,x,y,radius,tint(0,64),size*.074f);
            ring(c,x,y,radius,tint(0,248),size*.012f);
            ring(c,x,y,radius+size*(.029f+treble*.021f),tint(30,163),size*.004f);
            ring(c,x,y,size*(.282f+mid*.032f),tint(-25,208),size*.012f);
            return;
        }
        if(mode==2){
            for(int sign=-1;sign<=1;sign+=2){
                ribbon.rewind();float lastX=0,lastY=0;
                for(int i=0;i<96;i++){
                    int k=i<48?47-i:i-48;
                    float xx=x+size*(i/95f-.5f)*.98f,yy=y+sign*size*(.28f+strength*band(k,gain)*.14f+hit*.036f);
                    if(i==0)ribbon.moveTo(xx,yy);else ribbon.quadTo(lastX,lastY,(lastX+xx)/2,(lastY+yy)/2);
                    lastX=xx;lastY=yy;
                }
                p.setStrokeWidth(size*.024f);p.setColor(tint(sign*20,54));c.drawPath(ribbon,p);
                p.setStrokeWidth(size*.007f);p.setColor(tint(sign*20,245));c.drawPath(ribbon,p);
            }return;
        }
        float rad=size*(.268f+hit*.024f);
        for(int i=0;i<96;i++){
            int k=i<48?i:95-i;float v=band(k,gain)*strength;int j=4*i;
            if(mode==4){
                float xx=x+(i<48?1:-1)*size*(.27f+k*.0046f),h=size*(.009f+.243f*v+.055f*hit);
                lines[j]=lines[j+2]=xx;lines[j+1]=y-h;lines[j+3]=y+h;
            }else{
                float end=Math.min(size*.476f,rad+size*(.014f+.145f*v+.043f*hit));
                float dx=directions[2*i],dy=directions[2*i+1];
                lines[j]=x+dx*rad;lines[j+1]=y+dy*rad;lines[j+2]=x+dx*end;lines[j+3]=y+dy*end;
            }
        }
        p.setStrokeWidth(size*(mode==4?.0031f:.009f));c.drawLines(lines,p);
    }
    void onLightChanged(Runnable callback){lightChanged=callback;}
    float lightPulse(){return calm()||!PlaybackService.playing?0:Math.min(1,heavyMotion.section*.22f+heavyMotion.pulse*.95f);}
    float lightMid(){return reduced()||!PlaybackService.playing?0:mid;}
    float lightHigh(){return reduced()||!PlaybackService.playing?0:treble;}
    float lightPhase(){return phase;}
    private int tint(float hue,int alpha){Color.colorToHSV(accent,hsv);hsv[0]=(hsv[0]+hue+720)%360;hsv[1]=Math.max(.42f,hsv[1]);hsv[2]=.96f;return Color.HSVToColor(Math.max(0,Math.min(255,alpha)),hsv);}
    private void ring(Canvas c,float x,float y,float r,int color,float width){p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setColor(color);p.setStrokeWidth(width);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);}
    private void glow(Canvas c,float x,float y,float radius,float shift,int alpha){p.setShader(glowShader);p.setColor(Color.WHITE);p.setAlpha(alpha);c.drawCircle(x,y,radius,p);p.setShader(null);p.setAlpha(255);}
    private void resetRave(){bassSection.reset();for(SpectrumSignal.SectionRange range:haloRanges)range.reset();previousAbsoluteBass=0;heavyMotion.reset();motionAt=0;previousData=null;java.util.Arrays.fill(targets,0);bassTarget=highTarget=midTarget=rawMotion=otherMotion=0;mid=phase=beat=haloBass=0;lastHit=-10000;java.util.Arrays.fill(waves,-10000);}

    RelaySpectrum(Context c,Library library){super(c);lib=library;for(int i=0;i<haloRanges.length;i++)haloRanges[i]=new SpectrumSignal.SectionRange();setContentDescription("Now playing audio spectrum");for(int i=0;i<=256;i++){double a=i*Math.PI/128-Math.PI/2;sin[i]=(float)Math.sin(a);cos[i]=(float)Math.cos(a);}}
    private final Runnable frame=new Runnable(){public void run(){if(!active)return;long workStart=System.nanoTime();int mode=lib.prefs.getInt("visualQuality",0);quality=reduced()?15:pacing.fps(mode);boolean playing=PlaybackService.playing;boolean idle=!playing&& !wasPlaying&&generation==PlaybackService.captureGeneration&&id.equals(PlaybackService.currentId);if(idle){ui.postDelayed(this,85);return;}if(playing&&!reduced()&&!pacing.due(workStart,mode)){postOnAnimation(this);return;}wasPlaying=playing;long nextGeneration=PlaybackService.captureGeneration;if(nextGeneration!=generation){generation=nextGeneration;bassMin=bassMax=trebleMin=trebleMax=-1;pulse=baseline=previous=treble=0;java.util.Arrays.fill(levels,0);resetRave();}String next=PlaybackService.currentId;if(!id.equals(next)){id=next;bassMin=bassMax=trebleMin=trebleMax=-1;pulse=baseline=previous=treble=0;java.util.Arrays.fill(levels,0);resetRave();artStamp=CoverArt.savedStamp(lib,next);loadArt(next);}else if(!next.isEmpty()&&SystemClock.elapsedRealtime()>=nextArtCheck){nextArtCheck=SystemClock.elapsedRealtime()+2000;long stamp=CoverArt.savedStamp(lib,next);if(artStamp!=stamp){artStamp=stamp;loadArt(next);}}long now=SystemClock.elapsedRealtime();float motionDt=motionAt==0?.033f:Math.min(.07f,(now-motionAt)/1000f);motionAt=now;byte[] data=PlaybackService.playing?PlaybackService.spectrumSample():null;if(data!=null&&data.length>=8){int hz=PlaybackService.captureSampleRate;boolean quietFrame=calm();if(data!=previousData){boolean quietMode=quietFrame;previousData=data;bassTarget=SpectrumSignal.displayBand(data,hz,35,170);highTarget=SpectrumSignal.displayBand(data,hz,1800,9000);midTarget=SpectrumSignal.displayBand(data,hz,200,1800);rawMotion=quietMode?SpectrumSignal.motionPeak(data,hz,35,170):Math.max(SpectrumSignal.motionPeak(data,hz,35,125),.40f*SpectrumSignal.motionPeak(data,hz,126,170));otherMotion=SpectrumSignal.motionPeak(data,hz,200,9000);boolean displayScale=quietMode&&style(lib)!=5;for(int i=0;i<(quietMode?342:targets.length);i++)targets[i]=displayScale?SpectrumSignal.displayBin(data,hz,i):SpectrumSignal.haloBin(data,hz,i);}float bass=bassTarget,high=highTarget;float steps=motionDt*60f;float attack=1-(float)Math.exp(-motionDt*(quietFrame?78:55)),release=1-(float)Math.exp(-motionDt*(quietFrame?13:15));for(int i=0;i<(quietFrame?342:levels.length);i++){float v=quietFrame?targets[i]:haloRanges[i].spectrum(targets[i],motionDt);levels[i]+=(v-levels[i])*(v>levels[i]?attack:release);}if(bassMin<0){bassMin=bassMax=bass;}bassMin=bass<bassMin?bass:bassMin+(bass-bassMin)*.003f*steps;bassMax=bass>bassMax?bass:bassMax+(bass-bassMax)*.0007f*steps;float relative=Math.max(0,Math.min(1,(bass-bassMin)/Math.max(.075f,bassMax-bassMin)));if(!quietFrame)relative=bassSection.level(rawMotion,motionDt,.085f);if(trebleMin<0){trebleMin=trebleMax=high;}trebleMin=Math.min(high,trebleMin+(high-trebleMin)*.006f*steps);trebleMax=Math.max(high,trebleMax+(high-trebleMax)*.001f*steps);float ht=Math.max(0,Math.min(1,(high-trebleMin)/Math.max(.05f,trebleMax-trebleMin)));float lerp=1-(float)Math.exp(-motionDt*8);treble+=(ht-treble)*lerp;baseline+=(relative-baseline)*(1-(float)Math.pow(.97,steps));float hit=Math.max(0,Math.max((relative-previous-.009f)*1.5f,(rawMotion-previousAbsoluteBass-.006f)*2.5f));previousAbsoluteBass=rawMotion;previous=relative;beat=Math.max(Math.min(1,hit*4.0f)*(quietFrame?1:SpectrumSignal.clamp((rawMotion-.15f)/.16f)),beat*(float)Math.pow(.84,steps));float target=quietFrame?Math.max(relative*.88f,Math.min(1,rawMotion*1.65f)):SpectrumSignal.bassDrive(rawMotion,relative,otherMotion);haloBass+=(target-haloBass)*(1-(float)Math.exp(-motionDt*(quietFrame?(target>haloBass?55:12):(target>haloBass?96:19))));mid+=(midTarget-mid)*lerp;heavyMotion.step(rawMotion,relative,motionDt,!quietFrame,otherMotion);if(!quietFrame)haloBass=Math.max(haloBass,heavyMotion.pulse*.93f);pulse=reduced()?0:quietFrame?Math.min(.88f,beat*.55f+haloBass*.22f+treble*.11f):Math.min(1.5f,heavyMotion.pulse*intensity());phase+=motionDt*(.28f+mid*.4f+haloBass*.8f);}else{heavyMotion.reset();for(int i=0;i<levels.length;i++)levels[i]*=.7f;pulse*=.7f;treble*=.7f;mid*=.7f;beat*=.7f;haloBass*=.7f;if(!PlaybackService.playing){pulse=treble=mid=beat=haloBass=0;java.util.Arrays.fill(waves,-10000);}}invalidate();if(lightChanged!=null&&(!playing||heavyMotion.pulseAge==0||now-lastLight>= (quality<=30?100:50))){lastLight=now;lightChanged.run();}if(mode==0&&playing)pacing.sample(System.nanoTime()-workStart+lastDrawNs,lastFrameNs==0?0:workStart-lastFrameNs);lastFrameNs=workStart;if(!playing)ui.postDelayed(this,85);else if(reduced())ui.postDelayed(this,66);else postOnAnimation(this);}};
    private String coverId="";
    private void loadArt(String track){if(!track.equals(coverId)){cover=null;coverId=track;}int cached=CoverArt.trackAccent(lib,null,track);accent=Color.rgb((int)(Color.red(cached)*.67+84),(int)(Color.green(cached)*.67+84),(int)(Color.blue(cached)*.67+84));if(track.isEmpty())return;artwork.execute(()->{Bitmap b=CoverArt.loadFor(lib,track);ui.post(()->{if(!disposed&&track.equals(id)&&b!=null){cover=b;int c=CoverArt.trackAccent(lib,b,track);accent=Color.rgb((int)(Color.red(c)*.67+84),(int)(Color.green(c)*.67+84),(int)(Color.blue(c)*.67+84));invalidate();}});});}
    void start(){if(active||disposed)return;active=true;generation=-1;wasPlaying=false;lastFrameNs=0;pacing.reset();PlaybackService.retrySpectrum();ui.post(frame);}
    void stop(){active=false;ui.removeCallbacks(frame);removeCallbacks(frame);PlaybackService.spectrumActive(false);generation=-1;resetRave();pulse=treble=0;if(lightChanged!=null)lightChanged.run();}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    void dispose(){disposed=true;stop();artwork.shutdownNow();}
    private void drawOrganicRibbon(Canvas c,float x,float y,float size,float width,int step){
        ribbon.reset();ribbon.setFillType(Path.FillType.EVEN_ODD);int n=256/step;
        for(int sign=1;sign>=-1;sign-=2){int first=sign>0?0:256-step,last=sign>0?256-step:0;float frr=offsetRadius(first,width,sign),lrr=offsetRadius(last,width,sign);ribbon.moveTo(x+size*(cos[first]*frr+cos[last]*lrr)/2,y+size*(sin[first]*frr+sin[last]*lrr)/2);for(int k=0;k<n;k++){int i=sign>0?k*step:256-step-k*step,j=sign>0?((k+1)%n)*step:256-step-((k+1)%n)*step;float rr=offsetRadius(i,width,sign),nr=offsetRadius(j,width,sign);float px=x+size*cos[i]*rr,py=y+size*sin[i]*rr,nx=x+size*cos[j]*nr,ny=y+size*sin[j]*nr;ribbon.quadTo(px,py,(px+nx)/2,(py+ny)/2);}ribbon.close();}c.drawPath(ribbon,p);
    }
    private float offsetRadius(int i,float width,int sign){float half=width*widthFactors[i]*.5f;return sign>0?radii[i]+half:Math.max(.08f,radii[i]-half);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);long drawStart=System.nanoTime();float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;boolean quiet=calm();float x=w/2,y=h*.48f,size=Math.min(w,h),r=size*.23f*(1+(reduced()?0:.065f*Math.min(1,quiet?beat*.70f:heavyMotion.pulse)*intensity()));float b=PlaybackService.playing&&!reduced()?haloBass:0,m=lightMid(),hi=lightHigh(),t=phase; p.setStyle(Paint.Style.FILL);p.setShader(null);p.setStrokeCap(Paint.Cap.ROUND);cacheShaders(x,y,size);
        c.save();if(!quiet&&PlaybackService.playing){c.translate(heavyMotion.x*size*intensity(),heavyMotion.y*size*intensity());c.rotate(heavyMotion.angle*intensity(),x,y);}glow(c,x,y,size*.49f,0,37+(int)(b*64));
        float base=size*.265f;
        if(quiet){drawBands(c,x,y,size);}
        else{float strength=intensity(),hit=PlaybackService.playing?SpectrumSignal.clamp(heavyMotion.pulse):0;SpectrumSignal.haloDominant(levels,filtered);float sharp=SpectrumSignal.haloSharpness(filtered);int step=quality<=30?4:2;for(int i=0;i<=128;i+=step){double a=i*Math.PI/128-Math.PI/2;radii[i]=SpectrumSignal.haloRadius(filtered,a,PlaybackService.playing,b,strength,heavyMotion.phase,hit,heavyMotion.section,sharp);widthFactors[i]=SpectrumSignal.haloWidthFactor(filtered,a,PlaybackService.playing,b,heavyMotion.phase,hit);int j=(256-i)%256;radii[j]=radii[i];widthFactors[j]=widthFactors[i];}p.setShader(null);p.setStyle(Paint.Style.FILL);int layers=quality<=30?8:quality<=45?10:12;for(int layer=0;layer<layers;layer++){p.setColor(tint(12-layer*12/layers,Math.round(255*SpectrumSignal.haloGlowOpacity(b,layer,layers)*(1+.60f*hit))));drawOrganicRibbon(c,x,y,size,SpectrumSignal.haloGlowWidth(b,(layer+.5f)/layers)*(1+.25f*hit),step);}p.setColor(Color.WHITE);p.setShader(coreShader);p.setAlpha(Math.round(255*(.72f+.22f*hit)));drawOrganicRibbon(c,x,y,size,SpectrumSignal.haloCoreWidth(b)*(1+.30f*hit),step);p.setShader(null);p.setAlpha(255);if(PlaybackService.playing&&hi>.025f)for(int i=0;i<(quality<=30?12:32);i++){double a=i*2.399963;float d=size*(.40f+(i*37%101)/101f*.075f);p.setColor(tint((i%3-1)*32,(int)(hi*(28+(i%4)*30))));c.drawCircle(x+(float)Math.cos(a)*d,y+(float)Math.sin(a)*d,Math.max(.6f,size*(.0014f+(i%3)*.0008f)),p);}}
        ring(c,x,y,r+size*.010f,tint(0,160),Math.max(1,size*.003f));
        p.setColor(Color.rgb(20+Color.red(accent)/5,20+Color.green(accent)/5,20+Color.blue(accent)/5));c.drawCircle(x,y,r,p);if(cover!=null){c.save();clip.reset();clip.addCircle(x,y,r,Path.Direction.CW);c.clipPath(clip);int side=Math.min(cover.getWidth(),cover.getHeight()),left=(cover.getWidth()-side)/2,top=(cover.getHeight()-side)/2;p.setColor(Color.WHITE);oval.set(x-r,y-r,x+r,y+r);coverRect.set(left,top,left+side,top+side);c.drawBitmap(cover,coverRect,oval,p);c.restore();}else{p.setColor(accent);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(r*.8f);c.drawText("♫",x,y+r*.25f,p);}c.restore();p.setTextAlign(Paint.Align.CENTER);if(PlaybackService.playing&&!PlaybackService.captureStatus.isEmpty()){p.setTextSize(Math.max(10,Math.min(13,w/26)));p.setColor(0xffb6c4c8);statusPaint.set(p);CharSequence status=android.text.TextUtils.ellipsize(PlaybackService.captureStatus,statusPaint,w*.90f,android.text.TextUtils.TruncateAt.END);c.drawText(status.toString(),x,h*.94f,p);}lastDrawNs=System.nanoTime()-drawStart;
    }
}
