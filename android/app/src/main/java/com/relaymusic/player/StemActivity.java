package com.relaymusic.player;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Separate Android process keeps inference memory away from playback and the library. */
public final class StemActivity extends Activity {
    private static final AtomicBoolean active=new AtomicBoolean();
    private static final int TRACK=41,FOLDER=42;
    private int accent,base,ink,muted,panel;
    private boolean light,running,done;
    private Uri source;
    private Uri[] result;
    private String name;
    private StemJob job;
    private Button select,go,close,remove;
    private TextView title,status,storage;
    private CheckBox enhanced,precision,fast;
    private ProgressBar progress;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private int shade(int a,int b,float t){
        return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),Math.round(Color.green(a)*(1-t)+Color.green(b)*t),Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));
    }
    private GradientDrawable surface(int background,int r){
        GradientDrawable g=new GradientDrawable();g.setColor(background);g.setCornerRadius(dp(r));
        g.setStroke(dp(1),shade(background,accent,.20f));return g;
    }
    private LinearLayout column(){
        LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;
    }
    private void add(LinearLayout box,View v,int gap){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(gap);box.addView(v,p);
    }
    private TextView label(String s,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setLineSpacing(dp(2),1);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));return v;
    }
    private Button button(String s,boolean primary,View.OnClickListener listener){
        Button b=new Button(this);b.setAllCaps(false);b.setTextSize(15);b.setText(s);b.setMinHeight(dp(48));
        b.setTextColor(primary?(light?Color.WHITE:0xff101b24):accent);
        b.setBackground(surface(primary?accent:panel,16));b.setOnClickListener(listener);return b;
    }
    private CheckBox option(String text,boolean enabled){
        CheckBox b=new CheckBox(this);b.setText(text);b.setChecked(enabled);b.setMinHeight(dp(46));
        b.setButtonTintList(ColorStateList.valueOf(accent));b.setTextColor(ink);b.setTextSize(15);return b;
    }
    @Override public void onCreate(Bundle saved){
        Intent intent=getIntent();light=intent.getBooleanExtra("light",false);
        if(light)setTheme(R.style.RelayLightTheme);super.onCreate(saved);
        base=light?0xffedf4f9:0xff0d121c;panel=light?0xfffbfdff:0xff1a2332;
        ink=light?0xff152838:0xfff1f7ff;muted=light?0xff405970:0xffafc1d4;
        accent=intent.getIntExtra("accent",light?0xff126e5d:0xff8ce4c6);
        if(Color.luminance(accent)>(light?.23f:1f))accent=shade(accent,Color.BLACK,.42f);
        if(!light&&Color.luminance(accent)<.42f)accent=shade(accent,Color.WHITE,.54f);
        job=new StemJob(this,this::report);if(!active.get())new java.io.File(getCacheDir(),"relay-separation.pcm").delete();
        String input=intent.getStringExtra("source");source=input==null?null:Uri.parse(input);name=intent.getStringExtra("title");
        if(saved!=null){source=saved.getParcelable("source");name=saved.getString("name");}
        ScrollView page=new ScrollView(this);page.setFillViewport(true);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{shade(base,accent,.16f),base,shade(base,accent,.05f)}));
        if(Build.VERSION.SDK_INT>=35)page.setOnApplyWindowInsetsListener((v,in)->{
            Insets z=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(z.left,z.top,z.right,z.bottom);return in;
        });
        LinearLayout content=column();
        page.addOnLayoutChangeListener((v,x,y,r,b,ox,oy,or,ob)->{
            int edge=Math.max(dp(16),(r-x-v.getPaddingLeft()-v.getPaddingRight()-dp(516))/2);
            if(content.getPaddingLeft()!=edge)content.setPadding(edge,dp(22),edge,dp(24));
        });
        FrameLayout.LayoutParams frame=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_HORIZONTAL);
        page.addView(content,frame);setContentView(page);
        TextView brand=label("RELAY   /   AUDIO TOOLS",12,accent,true);brand.setLetterSpacing(.12f);add(content,brand,0);
        add(content,label("Separate audio",30,ink,true),8);
        add(content,label("Save vocals and instrumental as two stereo WAV files. The original stays unchanged.",15,muted,false),6);
        LinearLayout song=column();song.setPadding(dp(16),dp(14),dp(16),dp(14));song.setBackground(surface(panel,22));add(content,song,20);
        add(song,label("SOURCE",11,accent,true),0);
        title=label("",18,ink,true);title.setMaxLines(3);title.setEllipsize(android.text.TextUtils.TruncateAt.END);add(song,title,5);
        select=button("Choose audio file",false,v->{
            Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE);
            open.putExtra(Intent.EXTRA_LOCAL_ONLY,true);startActivityForResult(open,TRACK);
        });add(song,select,12);
        fast=option("Fast mode · less overlap",false);add(content,fast,10);
        enhanced=option("Extra cleanup",false);
        fast.setOnCheckedChangeListener((v,on)->{if(on)enhanced.setChecked(false);});
        enhanced.setOnCheckedChangeListener((v,on)->{if(on)fast.setChecked(false);});add(content,enhanced,12);
        add(content,label("A second pass can reduce bleed. It takes about twice as long.",13,muted,false),0);
        precision=option("24-bit WAV",Build.VERSION.SDK_INT>=31||BuildConfig.FULL);add(content,precision,6);
        add(content,label("Turn off for 16-bit compatibility. Both formats use 44.1 kHz stereo.",13,muted,false),0);
        storage=label("",13,muted,false);add(content,storage,16);
        status=label("",15,ink,true);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);add(content,status,14);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(accent));progress.setIndeterminateTintList(ColorStateList.valueOf(accent));
        progress.setMax(100);progress.setVisibility(View.GONE);add(content,progress,6);
        go=button("",true,v->{
            if(done){
                Intent data=new Intent();data.setClipData(ClipData.newRawUri("Vocals",result[0]));
                data.getClipData().addItem(new ClipData.Item(result[1]));data.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                setResult(RESULT_OK,data);finish();return;
            }
            if(source==null){select.performClick();return;}
            Intent choose=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            choose.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            startActivityForResult(choose,FOLDER);
        });add(content,go,14);
        close=button("Back to Relay",false,v->leave());add(content,close,10);
        remove=button("Remove separation model",false,v->{
            if(active.get())return;
            boolean deleted=job.model.delete();refresh();
            status.setText(deleted?"Model removed. Saved songs are unchanged.":"Could not remove model.");
        });add(content,remove,10);
        add(content,label("MDX-Net · UVR Inst HQ 4 by Anjok07 and aufr33. Audio is processed on this phone. Some bleed may remain.",12,muted,false),16);
        if(saved!=null){fast.setChecked(saved.getBoolean("fast"));enhanced.setChecked(saved.getBoolean("enhance"));precision.setChecked(saved.getBoolean("high",true));}
        refresh();
        if(saved!=null&&saved.getBoolean("working"))status.setText("Export was interrupted. Choose a folder to retry.");
    }
    private void refresh(){
        boolean installed=job.model.isFile();
        title.setText(source==null?"Choose a local song":name);
        select.setText(source==null?"Browse files":"Use another file");
        go.setText(source==null?"Choose audio":installed?"Choose folder & separate":"Choose folder & download model");
        storage.setText((installed?"Model ready. ":"First use downloads a 59 MB model. ")+"Allow 43 MB of temporary space per minute plus 21–32 MB per minute for the pair. You can switch apps.");
        remove.setVisibility(installed?View.VISIBLE:View.GONE);
        status.setText("");progress.setVisibility(View.GONE);
    }
    @Override protected void onSaveInstanceState(Bundle b){
        b.putParcelable("source",source);b.putString("name",name);b.putBoolean("working",running);
        b.putBoolean("fast",fast.isChecked());b.putBoolean("enhance",enhanced.isChecked());b.putBoolean("high",precision.isChecked());super.onSaveInstanceState(b);
    }
    @Override protected void onActivityResult(int request,int code,Intent data){
        super.onActivityResult(request,code,data);
        if(code!=RESULT_OK||data==null||data.getData()==null||running)return;
        Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){status.setText("Choose a local file or folder.");return;}
        if(request==TRACK){
            source=uri;name="Selected audio";
            try(android.database.Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(c!=null&&c.moveToFirst()&&!c.isNull(0))name=c.getString(0);
            }catch(RuntimeException ignored){}
            refresh();return;
        }
        if(request!=FOLDER||source==null)return;
        ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();getSystemService(ActivityManager.class).getMemoryInfo(mem);
        if(mem.lowMemory||mem.availMem<768L*1024*1024){status.setText("Low memory. Close other apps and try again.");return;}
        if(!active.compareAndSet(false,true)){status.setText("Wait for the previous job to stop.");return;}
        boolean cleanup=enhanced.isChecked(),high=precision.isChecked();
        boolean quick=fast.isChecked();fast.setEnabled(false);
        job.stop.set(false);running=true;AudioWork.begin(this,true);
        select.setEnabled(false);go.setVisibility(View.GONE);remove.setVisibility(View.GONE);close.setText("Cancel separation");
        enhanced.setEnabled(false);precision.setEnabled(false);report("Preparing…",-1);
        new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Uri[] pair=null;String failure="Unable to separate this file. Check the audio format and free space.";
            try{pair=job.run(source,uri,name,cleanup,high,quick);}
            catch(OutOfMemoryError err){failure="Low memory. Close other apps before retrying.";}
            catch(LinkageError err){failure="The separation engine is unavailable on this device.";}
            catch(Exception err){
                if(err instanceof IOException&&err.getMessage()!=null&&!err.getMessage().contains("/"))failure=err.getMessage();
                if(err instanceof SecurityException)failure="Choose a readable file and a writable folder.";
            }finally{
                AudioWork.finish(this,true);active.set(false);final String message=failure;final Uri[] saved=pair;
                runOnUiThread(()->finishJob(saved,message));
            }
        },"Relay separation").start();
    }
    private void report(String text,int percent){
        runOnUiThread(()->{
            if(isDestroyed()||!running||job.stop.get())return;
            AudioWork.report(text,percent);status.setText(text);progress.setVisibility(View.VISIBLE);progress.setIndeterminate(percent<0);
            if(percent>=0)progress.setProgress(percent);
        });
    }
    private void finishJob(Uri[] pair,String error){
        running=false;fast.setEnabled(true);if(isDestroyed()||isFinishing())return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        close.setEnabled(true);close.setText("Back to Relay");go.setVisibility(View.VISIBLE);refresh();
        if(pair==null){
            select.setEnabled(true);enhanced.setEnabled(true);precision.setEnabled(true);
            status.setText(job.stop.get()?"Cancelled. Your original song is unchanged.":error);return;
        }
        progress.setIndeterminate(false);progress.setProgress(100);result=pair;done=true;go.setText("Import both into Relay");close.setText("Done");
        select.setVisibility(View.GONE);remove.setVisibility(View.GONE);
        storage.setText("Both files are in your chosen folder. Importing adds copies to your offline library.");
        status.setText("Vocals and instrumental saved.");
    }
    void leave(){
        if(!running){finish();return;}
        job.cancel();close.setEnabled(false);status.setText("Stopping after this section…");
    }
    @Override public void onBackPressed(){if(running)moveTaskToBack(true);else leave();}
    @Override protected void onDestroy(){if(running)job.cancel();super.onDestroy();}
}
