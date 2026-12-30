package com.relaymusic.player;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.DocumentsContract;
import java.util.zip.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {

    private boolean lightAppearance=false;
    boolean isLightAppearance(){return lightAppearance;}
    int palette(int dark,int light){return lightAppearance?light:dark;}
    private boolean wantsLight(String mode){return "light".equals(mode)||("system".equals(mode)&&(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_NO);}
    private void initAppearance(){lightAppearance=wantsLight(getSharedPreferences("relay",0).getString("colorTheme","dark"));if(lightAppearance){setTheme(R.style.RelayLightTheme);BG=INK=0xffecf4fa;PANEL=SURFACE=0xfffafdff;TEXT=0xff182433;MUTED=SLATE=0xff43596b;ACCENT=MINT=0xff21634f;themedColor=INK;themedAccent=MINT;}}
    void appearanceDialog(){String[] modes={"dark","light","system"};String current=lib.prefs.getString("colorTheme","dark");int selected=java.util.Arrays.asList(modes).indexOf(current);new RelayDialog(this).setTitle("Color theme").setSingleChoiceItems(new String[]{"Dark","Light","System"},Math.max(0,selected),(d,i)->{lib.prefs.edit().putString("colorTheme",modes[i]).apply();d.dismiss();if(wantsLight(modes[i])!=lightAppearance){if(busy||SyncService.running||directOwned||!speechLoading.isEmpty()){note("Theme saved. Reopen Relay after your transfer finishes.");}else recreate();}}).setNegativeButton("Cancel",null).show();}
    @Override public void onConfigurationChanged(android.content.res.Configuration config){super.onConfigurationChanged(config);if(lib!=null&&wantsLight(lib.prefs.getString("colorTheme","dark"))!=lightAppearance&&!busy&&!SyncService.running&&!directOwned&&!Standalone.transferBusy())recreate();}
    private ReleaseUpdates releaseUpdates;
    private RelaySpectrum spectrum;private LinearLayout discovery;private TextView discoveryLabel;private final ExecutorService queryIO=Executors.newSingleThreadExecutor();private final ExecutorService searchIO=Executors.newSingleThreadExecutor();private volatile int searchGeneration=0;private final ExecutorService playbackIO=Executors.newSingleThreadExecutor();private boolean visualPage=false,speedDragging=false,visualTransitionPage=false;private Library lib;private LinearLayout root,player;private ListView list;private TrackAdapter adapter;private volatile boolean visible=false;private TextView status,storage,now,clock,largeNowTitle,endClock;private LinearLayout clockRow;private ProgressBar meter,transferMeter;private SeekBar seek;private Button play,repeat;private EditText search;private String tab="saved";private JSONArray remote=new JSONArray();private boolean busy=false,dragging=false;private volatile boolean closed=false;private boolean syncWasRunning=false,initialDiscover=false;private String lastSyncMessage="";
    private static final ExecutorService io=new ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,new LinkedBlockingQueue<Runnable>());private final ExecutorService poll=Executors.newFixedThreadPool(2);private final Handler ui=new Handler(Looper.getMainLooper());
    private int BG=0xff10151e,PANEL=0xff1b2635,TEXT=0xffedf1f7,MUTED=0xffa9bbcf,ACCENT=0xff96efd1;
    int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);} JSONObject obj(Object... vals){JSONObject j=new JSONObject();try{for(int i=0;i<vals.length;i+=2)j.put((String)vals[i],vals[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}return j;}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setFontFeatureSettings("kern");if(BuildConfig.FULL){t.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));t.setIncludeFontPadding(true);t.setLineSpacing(dp(1),1f);}return t;} LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;} LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    GradientDrawable shape(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(14));return d;}
    Button btn(String s,Runnable f){Button b=new RelayButton(this);b.setText(s);b.setAllCaps(false);b.setTextSize(13);b.setTextColor(TEXT);b.setMinHeight(dp(44));b.setMinimumHeight(dp(44));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(8),0,dp(8),0);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x229cefce),fullShape(PANEL,18),null));b.setBackgroundTintList(null);b.setStateListAnimator(null);b.setOnClickListener(v->f.run());if(BuildConfig.FULL){b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setLetterSpacing(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x223eaf98),fullShape(0x00232b37,12),fullShape(Color.WHITE,12)));}return b;}
    void weighted(LinearLayout l,View v){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(v instanceof Button){lp.setMargins(dp(2),dp(2),dp(2),dp(2));}l.addView(v,lp);} void note(String s){if(closed)return;DownloadItem item=downloadContext.get();if(item!=null){downloadProgress(item,s);return;}ui.post(()->{if(!closed)status.setText(s);});} void error(Exception e){String m=e.getMessage()==null?e.toString():e.getMessage();String low=m.toLowerCase(java.util.Locale.ROOT);if(low.contains("not a bot")||low.contains("sign in")||low.contains("sign-in")||low.contains("captcha"))m="YouTube requires verification. Try video playback, Open music, or import audio.";note(m);}
    // Full edition uses a dedicated, responsive native layout. Lite retains its original layout.
    private LinearLayout fullHeader, fullDiscover, fullLibrary, fullDevices, fullNav, fullVolume, fullTransport; private ImageButton miniPlay, nowPlay; private View playingBreathingRoom;
    private TextView fullHeading, fullSubtitle, fullStorage, fullArtist;
    private ImageView fullArt;private String lyricsImportId="";private boolean localScanRunning=false;private String lastLibraryTab="saved";
    private final Map<String,Button> fullTabs=new LinkedHashMap<>();
    private CoverArt covers;
    private long fullArtStamp=0;private String fullArtId="", fullView="discover",groupField="",groupValue="",sortField="title";private LinearLayout fullIdentity;private LinearLayout nowOptions;private Button fullStudioToggle;private boolean fullStudioExpanded=false;private String fullArtistId="",soundUiId="";private SeekBar songVolumeSlider,songSpeedSlider;private Button songPitchButton;private int themedColor=palette(0xff111923,0xffecf4fa),themedAccent=0xff96efd1;private TextView inlineLyric,inlineLyricNext;private android.animation.ValueAnimator lyricAnimator;private String lyricTrack="",lyricSource="",lyricShown="";private double lyricShownAt=-2;private final java.util.List<LyricCue> lyricCues=new java.util.ArrayList<>();private EditText librarySearch;private final Map<String,Long> captionAttempts=new LinkedHashMap<>();private final Set<String> captionLoading=new HashSet<>();private final ExecutorService captionIO=Executors.newFixedThreadPool(2);private final ExecutorService speechIO=Executors.newSingleThreadExecutor();private final Set<String> speechLoading=new HashSet<>();
    private int INK=0xff10151e, SURFACE=0xff1b2635, MINT=0xff96efd1, SLATE=0xffa9bbcf;
    GradientDrawable buttonShape(int color,int radius,boolean border){GradientDrawable d=fullShape(color,radius);if(border)d.setStroke(dp(1),palette(0xff303a46,0xffccd6e2));return d;}
    GradientDrawable fullShape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    GradientDrawable glassSurface(int radius){return glass(radius,false,false);}
    GradientDrawable glass(int radius,boolean row,boolean active){
        int base=lightAppearance?0xfffcfeff:0xff16202d;
        int tint=blend(base,themedAccent,active?.29f:row?.085f:.18f);
        int gleam=blend(tint,Color.WHITE,lightAppearance?.48f:row?.05f:.16f);
        int end=blend(base,palette(0xff7984e8,0xff8a99f2),row?.055f:.12f);
        int[] stops={gleam,blend(tint,base,.20f),blend(tint,base,active?.29f:.78f),active?tint:end};
        for(int i=0;i<stops.length;i++)stops[i]=(stops[i]&0x00ffffff)|(row&&!active?0xa9000000:0xd9000000);
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,stops);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1),active?themedAccent:lightAppearance?0x38245869:0x50d8fff9);
        return d;
    }
    int lightTint(int color){
        float[] hsv=new float[3];Color.colorToHSV(color,hsv);
        if(hsv[1]<.14f)return 0xff006c60;
        hsv[1]=Math.max(.69f,hsv[1]);hsv[2]=.64f;
        int result=Color.HSVToColor(hsv);
        while(Color.luminance(result)>.102f){hsv[2]-=.025f;result=Color.HSVToColor(hsv);}
        return result;
    }
    void gap(LinearLayout l,int height){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
    TextView heading(String s,int size){TextView t=text(s,size,TEXT);t.setTypeface(Typeface.create("sans-serif-medium",BuildConfig.FULL?Typeface.BOLD:Typeface.NORMAL));t.setIncludeFontPadding(true);return t;}
    void inset(LinearLayout l,int n){l.setPadding(dp(n),dp(n),dp(n),dp(n));}
    Button fullButton(String label,Runnable action,boolean primary){Button b=btn(label,action);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(8),0,dp(8),0);b.setMinWidth(0);b.setMinimumWidth(0);b.setTextSize(14);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x229cefce),buttonShape(primary?themedAccent:Color.TRANSPARENT,14,false),fullShape(Color.WHITE,14)));b.setTextColor(primary?(lightAppearance?Color.WHITE:INK):TEXT);b.setBackgroundTintList(null);b.setStateListAnimator(null);if(primary)b.setTag("relay-primary");return b;}
    LinearLayout libraryFilters;
    void fullTab(String key,String title,Runnable action){
        Button b=fullButton(title,action,false);
        b.setTextSize(11);b.setSingleLine();b.setGravity(Gravity.CENTER);
        b.setPadding(0,dp(6),0,dp(5));b.setIncludeFontPadding(false);
        b.setContentDescription(title);
        b.setCompoundDrawables(null,RelayButton.navigation(key,dp(21),b),null,null);
        b.setCompoundDrawablePadding(dp(4));
        b.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        fullTabs.put(key,b);weighted(fullNav,b);
    }
    void audioOutputDialog(){
        android.media.AudioManager manager=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
        ArrayList<android.media.AudioDeviceInfo> devices=new ArrayList<>();
        ArrayList<String> names=new ArrayList<>();
        names.add("System default");devices.add(null);int selected=0;
        for(android.media.AudioDeviceInfo d:manager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)){
            String label;
            switch(d.getType()){
                case 2:label="Phone speaker";break;
                case 3:case 4:label="Wired headphones";break;
                case 8:case 26:case 27:label="Bluetooth";break;
                case 9:case 10:label="HDMI";break;
                case 11:case 12:case 22:label="USB audio";break;
                case 23:label="Hearing aid";break;
                default:continue;
            }
            if(PlaybackService.preferredOutput!=null&&PlaybackService.preferredOutput.getId()==d.getId())selected=names.size();
            names.add(d.getType()==2?label:label+" · "+d.getProductName());devices.add(d);
        }
        new RelayDialog(this).setTitle("Preferred audio output").setSingleChoiceItems(names.toArray(new String[0]),selected,(dialog,i)->{
            boolean ok=PlaybackService.selectOutput(devices.get(i));
            dialog.dismiss();
            Toast.makeText(this,ok?"Requested "+names.get(i):"Device unavailable. Check system sound settings.",Toast.LENGTH_SHORT).show();
        }).setNegativeButton("Cancel",null).show();
    }
    void showFullLibrary(String which){if(which.equals("local")&&!musicPermission()){scanDeviceMusic();return;}searchGeneration++;loadingMoreResults=false;visualPage=false;tab=which;lastLibraryTab=which;fullView="library";updateVisual();render();}
    void openUnfilteredLibrary(String which){selectingSaved=false;selectedSaved.clear();groupField=groupValue="";if(librarySearch!=null)librarySearch.setText("");showFullLibrary(which);}
    private JSONArray readyMix=new JSONArray();
    private long mixTime;
    private int mixTicket, waitingForMix=-1;
    private boolean warmingMix;
    private static final long MIX_TTL=30*60*1000L;
    private boolean freshMix(){
        long age=System.currentTimeMillis()-mixTime;
        return readyMix.length()>0&&age>=0&&age<MIX_TTL;
    }
    private boolean cacheMix(JSONArray songs){
        if(!lib.prefs.getBoolean("relatedMusic",true))return false;
        JSONArray safe=new JSONArray();
        for(int i=0;i<songs.length()&&safe.length()<30;i++){
            JSONObject track=songs.optJSONObject(i);
            if(track!=null&&safeMusic520(track)&&!videoId(track).isEmpty())safe.put(track);
        }
        if(safe.length()==0)return false;
        readyMix=safe;mixTime=System.currentTimeMillis();
        // Keep only compact song metadata. Never save stream URLs or artwork here.
        JSONArray cache=new JSONArray();
        for(int i=0;i<safe.length();i++){
            JSONObject row=safe.optJSONObject(i),copy=new JSONObject();
            try{
                for(String key:new String[]{"id","youtubeId","title","artist","duration","published","musicCategory","musicTrack","recommendReason"}){
                    Object field=row.opt(key);
                    if(field instanceof String&&((String)field).length()>400)field=((String)field).substring(0,400);
                    if(field instanceof String||field instanceof Number||field instanceof Boolean)copy.put(key,field);
                }
                cache.put(copy);
            }catch(Exception ignored){}
        }
        getSharedPreferences("discovery",0).edit().putLong("time",mixTime).putString("mix",cache.toString()).apply();
        return true;
    }
    private void preloadMix(){
        if(!BuildConfig.FULL||!lib.prefs.getBoolean("relatedMusic",true)||warmingMix)return;
        if(readyMix.length()==0){
            SharedPreferences saved=getSharedPreferences("discovery",0);
            try{readyMix=new JSONArray(saved.getString("mix","[]"));mixTime=saved.getLong("time",0);}
            catch(Exception ignored){readyMix=new JSONArray();}
        }
        if(readyMix.length()==0){
            // A local first page is also available on metered networks and before consent.
            for(JSONObject row:browse.saved){
                if(safeMusic520(row))readyMix.put(row);
                if(readyMix.length()==20)break;
            }
        }
        if(freshMix()||!lib.prefs.getBoolean("onlineConsent",false)||!lib.prefs.getBoolean("quickStart",true)
                ||!CoverArt.connected(this)||PlaybackService.loading||Standalone.transferBusy())return;
        android.net.ConnectivityManager network=getSystemService(android.net.ConnectivityManager.class);
        if(network==null||network.isActiveNetworkMetered())return;
        final int ticket=++mixTicket;
        warmingMix=true;
        // One flat metadata request, separate from the playback and user search queues.
        Thread worker=new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            JSONArray songs=new JSONArray();
            try{
                ArrayList<String> artists=ListeningStats.favoriteArtists(this);
                String seed=artists.isEmpty()?"instrumental electronic":artists.get((int)((System.currentTimeMillis()/86400000L)%artists.size()));
                if(artists.isEmpty()){
                    for(JSONObject t:lib.saved()){
                        String artist=t.optString("artist").trim();
                        if(!artist.isEmpty()&&!artist.equalsIgnoreCase("unknown")&&MusicDiscovery.query(artist)){
                            seed=artist;if(t.optBoolean("favorite"))break;
                        }
                    }
                }
                if(!closed&&!network.isActiveNetworkMetered()&&!PlaybackService.loading&&!Standalone.transferBusy()
                        &&lib.prefs.getBoolean("relatedMusic",true)){
                    songs=Standalone.search(this,seed.substring(0,Math.min(165,seed.length()))+" music",24);
                }
            }catch(Exception ignored){}
            final JSONArray batch=songs;
            ui.post(()->{
                if(closed||ticket!=mixTicket)return;
                warmingMix=false;
                if(batch!=null&&batch.length()>0)cacheMix(batch);
                if(waitingForMix==searchGeneration&&tab.equals("discover")){
                    waitingForMix=-1;
                    if(freshMix()){remote=readyMix;resultPage=0;render();if(visible&&!visualPage)note("For you");}
                    else if(remote.length()==0&&visible&&!visualPage)discover();
                }
            });
        },"Relay-Discover");
        worker.start();
    }
    void showFullDiscover(){
        visualPage=false;fullView="discover";
        boolean entering=!tab.equals("discover")&&!tab.equals("search");
        if(entering){
            searchGeneration++;tab="discover";resultPage=0;loadingMoreResults=canLoadMoreResults=false;
            activeSearchQuery="";remote=readyMix;
            if(discoveryLabel!=null)discoveryLabel.setText("FOR YOU");
        }
        updateVisual();render();
        if(!tab.equals("discover")||!lib.prefs.getBoolean("relatedMusic",true))return;
        if(warmingMix){waitingForMix=searchGeneration;return;}
        if(remote.length()==0||entering&&!freshMix()&&CoverArt.connected(this))discover();
    }
    private ListView transfers;
    private final ArrayList<DownloadItem> recentTransfers=new ArrayList<>();
    private final BaseAdapter transferRows=new BaseAdapter(){
        public int getCount(){return recentTransfers.size()+1;}
        public Object getItem(int i){return i==0?null:recentTransfers.get(i-1);}
        public long getItemId(int i){return i;}
        public int getViewTypeCount(){return 2;}
        public int getItemViewType(int i){return i==0?0:1;}
        public View getView(int i,View old,ViewGroup parent){
            LinearLayout card=old==null?col():(LinearLayout)old;
            if(old==null){inset(card,14);card.addView(heading("",16));gap(card,5);card.addView(text("",13,SLATE));}
            card.setBackground(glassSurface(18));
            TextView label=(TextView)card.getChildAt(0),detail=(TextView)card.getChildAt(2);
            if(i==0){
                label.setText(downloadsRunning+" active   ·   "+waitingDownloads.size()+" queued");
                detail.setText(recentTransfers.isEmpty()?"No transfers this session. Saved songs are in Library.":"Recent transfers on this device. Find saved tracks in Library.");
            }else{
                DownloadItem item=recentTransfers.get(i-1);label.setText(item.title);detail.setText(item.detail);
                detail.setTextColor(item.detail.startsWith("Failed")?palette(0xffffa6ad,0xffa12535):item.running?themedAccent:SLATE);
            }
            return card;
        }
    };
    private void openTransfers(){
        searchGeneration++;loadingMoreResults=false;visualPage=false;tab="transfers";fullView="downloads";
        remote=new JSONArray();updateVisual();render();refreshTransfers();
    }
    private boolean refreshPending;
    private void refreshTransfers(){
        if(transfers==null||!tab.equals("transfers")||visualPage)return;
        recentTransfers.clear();
        for(DownloadItem item:downloadItems.values())if(!item.finished)recentTransfers.add(item);
        int split=recentTransfers.size();for(DownloadItem item:downloadItems.values())if(item.finished)recentTransfers.add(split,item);
        transferRows.notifyDataSetChanged();
    }
    void showFullDevices(){searchGeneration++;loadingMoreResults=false;visualPage=false;fullView="devices";if(!tab.equals("shared"))remote=new JSONArray();tab="shared";updateVisual();render();}
    Button profileBadge;
    String profileName(){return lib.prefs.getString("displayName","").trim();}
    boolean snow(){int m=java.util.Calendar.getInstance().get(java.util.Calendar.MONTH);return lib.prefs.getBoolean("winterGlass",m==11||m==0);}
    void updateBadge(){if(profileBadge==null)return;String n=profileName();profileBadge.setText(n.isEmpty()?(snow()?"❄":"◎"):n.substring(0,n.offsetByCodePoints(0,1)).toUpperCase(java.util.Locale.ROOT));profileBadge.setBackground(glass(22,false,true));if(mark520!=null){mark520.setColorFilter(themedAccent);mark520.invalidate();}
        if(photo520!=null){profileBadge.setText("");profileBadge.setBackground(new android.graphics.drawable.BitmapDrawable(getResources(),photo520));profileBadge.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View v,android.graphics.Outline out){out.setOval(0,0,v.getWidth(),v.getHeight());}});profileBadge.setClipToOutline(true);}}
    private java.lang.ref.WeakReference<ImageView> portraitView;
    private void syncPortrait(){
        ImageView v=portraitView==null?null:portraitView.get();if(v==null)return;
        if(photo520==null)v.setImageResource(R.drawable.relay_icon);else v.setImageBitmap(photo520);
    }
    private void framePortrait(android.graphics.Bitmap source){
        if(closed)return;
        LinearLayout layout=col();inset(layout,16);
        ImageView sample=new ImageView(this);
        int side=Math.max(100,Math.min(218,getResources().getConfiguration().screenHeightDp/4));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(side),dp(side));lp.gravity=Gravity.CENTER_HORIZONTAL;
        layout.addView(sample,lp);sample.setBackground(glassSurface(side/2));sample.setClipToOutline(true);
        sample.setScaleType(ImageView.ScaleType.MATRIX);sample.setImageBitmap(source);
        SeekBar[] control=new SeekBar[3];String[] labels={"Zoom","Horizontal","Vertical"};
        for(int k=0;k<3;k++){
            layout.addView(text(labels[k],13,SLATE));SeekBar slider=new SeekBar(this);slider.setMax(100);slider.setProgress(k==0?0:50);
            slider.setContentDescription(labels[k]);slider.setProgressTintList(android.content.res.ColorStateList.valueOf(themedAccent));
            layout.addView(slider,new LinearLayout.LayoutParams(-1,dp(42)));control[k]=slider;
        }
        android.graphics.Matrix matrix=new android.graphics.Matrix();
        Runnable change=()->{
            int size=dp(side);float scale=(float)size/Math.min(source.getWidth(),source.getHeight())*(1+control[0].getProgress()/50f);
            matrix.setScale(scale,scale);matrix.postTranslate((size-source.getWidth()*scale)*control[1].getProgress()/100f,(size-source.getHeight()*scale)*control[2].getProgress()/100f);
            sample.setImageMatrix(matrix);
        };
        for(SeekBar bar:control)bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int p,boolean user){change.run();}
        });
        change.run();ScrollView sc=new ScrollView(this);sc.addView(layout);
        new RelayDialog(this).setTitle("Adjust picture").setView(sc).setNegativeButton("Cancel",null).setPositiveButton("Apply",(d,i)->{
            android.graphics.Matrix frame=new android.graphics.Matrix(matrix);frame.postScale(384f/dp(side),384f/dp(side));
            indexWorker.execute(()->{
                android.graphics.Bitmap result=android.graphics.Bitmap.createBitmap(384,384,android.graphics.Bitmap.Config.ARGB_8888);
                new android.graphics.Canvas(result).drawBitmap(source,frame,new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                try(FileOutputStream out=openFileOutput("portrait.jpg",MODE_PRIVATE)){result.compress(android.graphics.Bitmap.CompressFormat.JPEG,94,out);}
                catch(IOException err){ui.post(()->note("Unable to save picture"));return;}
                ui.post(()->{if(!closed){photo520=result;updateBadge();syncPortrait();}});
            });
        }).show();
    }
    void profilePage(){
        LinearLayout body=col();body.setPadding(dp(21),dp(18),dp(21),dp(8));
        ImageView photo=new ImageView(this);photo.setBackground(glassSurface(48));photo.setClipToOutline(true);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);photo.setContentDescription("View and adjust profile picture");
        LinearLayout.LayoutParams avatar=new LinearLayout.LayoutParams(dp(96),dp(96));avatar.gravity=Gravity.CENTER_HORIZONTAL;
        body.addView(photo,avatar);portraitView=new java.lang.ref.WeakReference<>(photo);syncPortrait();gap(body,10);
        photo.setOnClickListener(v->{if(photo520!=null)framePortrait(photo520);else startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),1602);});
        String n=profileName();
        LinearLayout photoTools=row();body.addView(photoTools);
        for(String label:new String[]{"Choose","Adjust","Remove"}){
            Button action=fullButton(label,()->{
                if(label.equals("Choose"))startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),1602);
                else if(label.equals("Adjust"))photo.performClick();
                else if(photo520!=null)new RelayDialog(this).setTitle("Remove picture?").setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,i)->{new File(getFilesDir(),"portrait.jpg").delete();photo520=null;updateBadge();syncPortrait();}).show();
            },false);
            action.setTextColor(label.equals("Remove")?SLATE:themedAccent);action.setPadding(0,0,0,0);action.setSingleLine(true);
            action.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);weighted(photoTools,action);
        }
        gap(body,12);body.addView(text("DISPLAY NAME",11,SLATE));gap(body,6);
        EditText edit=new EditText(this);edit.setSingleLine();edit.setHint("Your name");edit.setText(n);edit.setTextColor(TEXT);
        edit.setBackground(glassSurface(15));edit.setPadding(dp(14),dp(12),dp(14),dp(12));
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});body.addView(edit);
        gap(body,14);
        Switch winter=new Switch(this);winter.setText("Winter glass  ❄");winter.setTextColor(TEXT);winter.setChecked(snow());winter.setMinHeight(dp(48));body.addView(winter);
        Switch quick=new Switch(this);quick.setText("Quick start on Wi-Fi");quick.setTextColor(TEXT);quick.setChecked(lib.prefs.getBoolean("quickStart",true));quick.setMinHeight(dp(48));if(BuildConfig.FULL)body.addView(quick);
        gap(body,14);LinearLayout links=row();body.addView(links);
        Button stats=fullButton("Listening stats",this::listeningStatsDialog,false),forgot=fullButton("Rediscover",this::forgottenPage,false);
        for(Button link:new Button[]{stats,forgot}){link.setBackground(glassSurface(15));link.setSingleLine(true);link.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);weighted(links,link);}
        ScrollView sc=new ScrollView(this);sc.addView(body);
        new RelayDialog(this).setTitle("Your profile").setView(sc).setNegativeButton("Close",null).setPositiveButton("Save",(d,w)->{
            lib.prefs.edit().putString("displayName",edit.getText().toString().trim()).putBoolean("winterGlass",winter.isChecked()).putBoolean("quickStart",quick.isChecked()).apply();
            updateBadge();glowColor=0;refreshPlayerBackground();if(BuildConfig.FULL)updateFullPage();
        }).show();
    }
    static ArrayList<String> forgotten(JSONObject library,JSONObject stats){
        ArrayList<String> ids=new ArrayList<>();long cutoff=System.currentTimeMillis()-14L*86400000;
        for(Iterator<String> it=library.keys();it.hasNext();){
            String id=it.next();JSONObject t=library.optJSONObject(id),h=stats.optJSONObject(id);if(t==null)continue;
            long last=Math.max(t.optLong("played"),h==null?0:h.optLong("lastHeard"));
            if(last>0&&last<cutoff&&(t.optBoolean("favorite")||h!=null&&h.optInt("plays")>=3))ids.add(id);
        }
        ids.sort((x,y)->Long.compare(library.optJSONObject(x).optLong("played"),library.optJSONObject(y).optLong("played")));return ids;
    }
    void forgottenPage(){
        indexWorker.execute(()->{
            JSONObject m=lib.metadata();ArrayList<String> ids=forgotten(m,new ListeningStats(this).tracks);
            ArrayList<String> titles=new ArrayList<>();ArrayList<String> playable=new ArrayList<>();
            for(String id:ids)if(lib.has(id)||!videoId(m.optJSONObject(id)).isEmpty()){playable.add(id);titles.add(m.optJSONObject(id).optString("title",id));}
            ui.post(()->{if(closed)return;RelayDialog d=new RelayDialog(this);d.setTitle("Forgotten favourites");
                if(titles.isEmpty())d.setMessage("Star a song or play it three times. After two weeks away it can appear here.");
                else d.setItems(titles.toArray(new String[0]),(x,i)->{String id=playable.get(i);if(lib.has(id))start(id);else playOnline(m.optJSONObject(id),false);});
                d.setNegativeButton("Close",null).show();
            });
        });
    }
    private boolean smallHeight(){return getResources().getConfiguration().screenHeightDp<590;}
    private void showSoundControls(){
        if(!smallHeight()&&getResources().getConfiguration().screenHeightDp>=720){
            fullStudioExpanded=!fullStudioExpanded;updateFullPage();return;
        }
        if(fullVolume.getParent()!=player)return;
        player.removeView(fullVolume);ScrollView wrap=new ScrollView(this);wrap.setPadding(dp(16),dp(12),dp(16),dp(6));
        fullVolume.setVisibility(View.VISIBLE);wrap.addView(fullVolume);
        AlertDialog modal=new RelayDialog(this).setTitle("Volume & speed").setView(wrap).setPositiveButton("Done",null).show();
        modal.setOnDismissListener(d->{wrap.removeView(fullVolume);fullVolume.setVisibility(View.GONE);player.addView(fullVolume);});
    }
    // Reserve the centre independent of the text width of the skip buttons.
    private ImageButton transportToggle(int iconDp){
        ImageButton button=new ImageButton(this);
        int pad=dp(iconDp==30?13:12);
        button.setPadding(pad,pad,pad,pad);
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setStateListAnimator(null);
        button.setOnClickListener(v->command("toggle",0));
        styleTransport(button);
        return button;
    }
    private void styleTransport(ImageButton button){
        int fg=Color.luminance(themedAccent)>.18f?Color.BLACK:Color.WHITE;
        button.setImageTintList(android.content.res.ColorStateList.valueOf(fg));
        button.setBackgroundTintList(null);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf((fg&0xffffff)|0x30000000),
            fullShape(themedAccent,32),null));
    }
    private int lastTransport=-1;
    private void refreshTransport(){
        boolean enabled=!PlaybackService.currentId.isEmpty();
        boolean pause=enabled&&(PlaybackService.playing||PlaybackService.loading);
        int state=!enabled?0:pause?2:1;
        if(lastTransport==state)return;
        if(BuildConfig.FULL){
            if(nowPlay==null||miniPlay==null)return;
            for(ImageButton button:new ImageButton[]{nowPlay,miniPlay}){
                button.setImageResource(pause?R.drawable.relay_pause:R.drawable.relay_play);
                button.setContentDescription(pause?"Pause":"Play");
                button.setEnabled(enabled);
            }
        }else{
            if(play==null)return;
            setChanged(play,pause?"Pause":"Play");
            play.setEnabled(enabled);
        }
        lastTransport=state;
    }
    private boolean collapsed;
    private float chromeFraction=1f;
    private android.animation.ValueAnimator headerSlide;
    private final ArrayList<BrowseBand> chromeBands=new ArrayList<>();
    private View stickyQuery;

    // Keep each child's own visibility rules. The search bar, list and visual
    // surfaces stay outside these groups. All groups fold in a single pass.
    private final class BrowseBand extends LinearLayout{
        BrowseBand(){super(MainActivity.this);setOrientation(VERTICAL);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            super.onMeasure(widthSpec,heightSpec);
            if(chromeFraction<1f)setMeasuredDimension(getMeasuredWidth(),Math.round(getMeasuredHeight()*chromeFraction));
        }
    }
    private void groupControls(){
        stickyQuery=(View)search.getParent();
        BrowseBand band=null;
        for(int i=0;i<root.getChildCount();){
            View child=root.getChildAt(i);
            if(child==stickyQuery||child==list||child==transfers||child==reader||child==spectrum||
               child==inlineLyric||child==inlineLyricNext){
                band=null;i++;continue;
            }
            root.removeViewAt(i);
            if(band==null){
                band=new BrowseBand();chromeBands.add(band);
                root.addView(band,i++,new LinearLayout.LayoutParams(-1,-2));
            }
            band.addView(child);
        }
        installScroll();
    }
    private void applyChrome(float value){
        chromeFraction=value;
        for(BrowseBand band:chromeBands){
            band.setVisibility(value<=0f?View.GONE:View.VISIBLE);
            band.setAlpha(value);band.requestLayout();
        }
    }
    private void compactHeader(boolean compact,boolean animate){
        if(chromeBands.isEmpty()||compact&&(visualPage||stickyQuery.getVisibility()!=View.VISIBLE||selectingSaved))return;
        if(compact==collapsed&&(animate||chromeFraction==(compact?0f:1f)))return;
        if(headerSlide!=null)headerSlide.cancel();
        collapsed=compact;
        float target=compact?0f:1f;
        if(!animate||!motionAllowed()){applyChrome(target);return;}
        headerSlide=android.animation.ValueAnimator.ofFloat(chromeFraction,target);
        headerSlide.setDuration(175);
        headerSlide.addUpdateListener(frame->applyChrome((Float)frame.getAnimatedValue()));
        headerSlide.start();
    }
    @Override public void onBackPressed(){
        if(collapsed){compactHeader(false,true);return;}
        super.onBackPressed();
    }
    private void installScroll(){
        list.setOnTouchListener(new View.OnTouchListener(){
            float y;
            public boolean onTouch(View v,MotionEvent e){
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN)y=e.getRawY();
                if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&Math.abs(y-e.getRawY())>dp(25)){
                    if(y<e.getRawY()){if(!v.canScrollVertically(-1))compactHeader(false,true);}
                    else if(v.canScrollVertically(1)||v.canScrollVertically(-1))compactHeader(true,true);
                    y=e.getRawY();
                }
                return false;
            }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int state){
                listInMotion=state!=SCROLL_STATE_IDLE;
                if(covers!=null)covers.setFlinging(state==SCROLL_STATE_FLING);
                syncBeat();
            }
            public void onScroll(AbsListView v,int first,int count,int total){if(collapsed&&chromeFraction==0f&&first==0&&!v.canScrollVertically(-1))compactHeader(false,true);}
        });
    }
    private Button lyricsControl;
    private ImageButton orderButton,repeatButton;
    private ArrayList<String> natural,randomized;

    private void transportIcon(ImageButton button,int resource,int color){
        button.setImageResource(resource);
        button.setImageTintList(android.content.res.ColorStateList.valueOf(color));
    }
    private ImageButton transportAction(LinearLayout controls,int resource,String label,Runnable action){
        ImageButton button=transportButton(resource,label,action);
        controls.addView(button,new LinearLayout.LayoutParams(0,dp(52),1f));
        return button;
    }
    private ImageButton transportButton(int resource,String label,Runnable action){
        ImageButton button=new ImageButton(this);
        button.setPadding(dp(6),dp(6),dp(6),dp(6));
        button.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        button.setMinimumWidth(0);button.setMinimumHeight(0);
        button.setStateListAnimator(null);button.setBackgroundTintList(null);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x3395dbd9),null,fullShape(Color.WHITE,24)));
        transportIcon(button,resource,TEXT);button.setContentDescription(label);
        button.setOnClickListener(v->action.run());
        return button;
    }
    private void orderStyle(){
        if(orderButton==null)return;
        boolean on=randomized!=null;
        transportIcon(orderButton,on?R.drawable.relay_shuffle:R.drawable.relay_order,on?themedAccent:TEXT);
        orderButton.setSelected(on);orderButton.setContentDescription(on?"Restore normal order":"Shuffle upcoming songs");
    }
    private void toggleOrder(){
        ArrayList<String> q=queueIds();
        if(randomized!=null&&randomized.equals(q)){
            PlaybackService.setQueue520(natural);natural=randomized=null;orderStyle();note("Normal order");return;
        }
        int start=q.indexOf(PlaybackService.currentId)+1;
        if(start==0||start+1>=q.size()){note("Queue two more tracks to shuffle");return;}
        natural=new ArrayList<>(q);Collections.shuffle(q.subList(start,q.size()));
        if(q.get(start).equals(natural.get(start)))Collections.swap(q,start,start+1);
        randomized=q;PlaybackService.setQueue520(q);orderStyle();note("Shuffle on");
    }
    void setupFull(){loadPortrait();
        covers=new CoverArt(this,lib);root.setBackgroundColor(INK);
        fullHeader=row();ImageView logo=new ImageView(this){
            final android.graphics.Paint shadow=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c){
                float r=getWidth()*.4f;shadow.setStyle(android.graphics.Paint.Style.STROKE);shadow.setStrokeWidth(r*.24f);
                shadow.setShadowLayer(dp(2),0,dp(1),0x65000000);shadow.setColor(0x27000000);
                c.drawCircle(getWidth()/2f,getHeight()/2f,r,shadow);super.onDraw(c);
                if(snow()){
                    shadow.clearShadowLayer();shadow.setStyle(android.graphics.Paint.Style.FILL);shadow.setColor(0xffe15b65);
                    c.drawCircle(r*2.03f,r*.45f,r*.34f,shadow);
                    shadow.setColor(Color.WHITE);c.drawCircle(r*2.22f,r*.19f,r*.15f,shadow);
                }
            }
        };logo.setLayerType(View.LAYER_TYPE_SOFTWARE,null);mark520=logo;logo.setColorFilter(themedAccent);logo.setImageResource(R.drawable.relay_icon);fullHeader.addView(logo,new LinearLayout.LayoutParams(dp(32),dp(32)));LinearLayout name=col();name.setPadding(dp(8),0,0,0);name.addView(heading(getResources().getConfiguration().screenWidthDp<360?"Relay":"Relay Music",19));((TextView)name.getChildAt(0)).setSingleLine(true);((TextView)name.getChildAt(0)).setEllipsize(android.text.TextUtils.TruncateAt.END);
        fullHeader.addView(name,new LinearLayout.LayoutParams(0,-2,1));Button settings=fullButton("⚙",this::fullSettings,false);settings.setTextSize(22);settings.setBackground(glassSurface(16));settings.setContentDescription("Settings");fullHeader.addView(settings,new LinearLayout.LayoutParams(dp(48),dp(48)));profileBadge=fullButton("",this::profilePage,false);
        profileBadge.setContentDescription("Your profile");profileBadge.setTextSize(17);
        LinearLayout.LayoutParams badgeLayout=new LinearLayout.LayoutParams(dp(48),dp(48));badgeLayout.setMarginEnd(dp(6));fullHeader.addView(profileBadge,2,badgeLayout);
        fullHeader.setBackground(glassSurface(21));inset(fullHeader,4);updateBadge();
        view520=fullButton(lib.prefs.getBoolean("tile520",false)?"☰":"▦",this::switchTiles,false);view520.setContentDescription("Switch grid and list");view520.setTextSize(21);
        root.addView(fullHeader);
        fullHeading=heading("Discover",32);fullHeading.setPadding(dp(3),dp(10),dp(3),dp(5));root.addView(fullHeading);fullSubtitle=text("Find your next mix.",14,SLATE);fullSubtitle.setPadding(0,0,0,dp(8));root.addView(fullSubtitle);
        fullDiscover=col();LinearLayout query=row();query.setBackground(glassSurface(18));inset(query,2);search=new EditText(this);search.setTextColor(TEXT);search.setHintTextColor(SLATE);search.setSingleLine();search.setTextSize(16);search.setBackgroundColor(Color.TRANSPARENT);search.setPadding(dp(12),dp(9),dp(6),dp(9));search.setHint("Songs, artists, mixes");search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);weighted(query,search);Button go=fullButton("⌕",this::find,false);
        scopeButton=fullButton("Music ▾",this::searchScope,false);scopeButton.setTextSize(12);query.addView(scopeButton,0);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){if(localTab()&&librarySearch!=null&&!s.toString().equals(librarySearch.getText().toString()))librarySearch.setText(s);}
            public void afterTextChanged(android.text.Editable e){}
        });go.setTextSize(24);go.setContentDescription("Search music");query.addView(go,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout.LayoutParams searchSpace=new LinearLayout.LayoutParams(-1,-2);searchSpace.setMargins(0,dp(5),0,dp(6));root.addView(query,searchSpace);unifiedBar=query;if(getResources().getConfiguration().screenHeightDp>=780)fullDiscover.addView(fullButton("Open music catalog ›",this::catalogDialog,false));search.setOnEditorActionListener((v,a,event)->{find();return true;});discoveryLabel=heading("For you",18);discoveryLabel.setPadding(0,dp(8),0,dp(4));fullDiscover.addView(discoveryLabel);discovery=row();fullDiscover.addView(discovery);root.addView(fullDiscover);recommendations();
        fullLibrary=col();LinearLayout budget=col();budget.setBackground(glassSurface(16));inset(budget,10);storage=heading("Offline storage",18);budget.addView(storage);storage.setTextSize(13);meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);meter.setMax(1000);meter.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));budget.addView(meter,new LinearLayout.LayoutParams(-1,dp(4)));fullLibrary.addView(budget);if(smallHeight()){
            budget.setVisibility(View.GONE);
            fullHeader.getChildAt(0).setOnClickListener(v->new RelayDialog(this).setTitle("Offline storage").setMessage(storage.getText()).setPositiveButton("Done",null).show());
        }LinearLayout filters=row();libraryFilters=filters;weighted(filters,fullButton("All",()->openUnfilteredLibrary("all"),false));weighted(filters,fullButton("Downloads",()->openUnfilteredLibrary("saved"),false));weighted(filters,fullButton("Local",()->showFullLibrary("local"),false));weighted(filters,fullButton("Favorites",()->showFullLibrary("favorites"),false));weighted(filters,fullButton("History",()->showFullLibrary("recent"),false));filters.addView(fullButton("Up next",this::nextPage,false));filters.addView(fullButton("Shuffle",this::shuffleUpcoming,false));
        HorizontalScrollView filterScroll=new HorizontalScrollView(this);filterScroll.setHorizontalScrollBarEnabled(false);filterScroll.setFillViewport(true);Button tileFilter=fullButton("Grid / list",this::switchTiles,false);filters.addView(tileFilter);
        filterScroll.addView(filters,new HorizontalScrollView.LayoutParams(-1,-2));for(int i=0;i<filters.getChildCount();i++){View child=filters.getChildAt(i);child.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));}filterScroll.setPadding(0,dp(4),0,dp(4));fullLibrary.addView(filterScroll);librarySearch=new EditText(this);librarySearch.setSingleLine();librarySearch.setTextColor(TEXT);librarySearch.setHintTextColor(SLATE);librarySearch.setHint("Search your library");librarySearch.setTextSize(15);librarySearch.setBackground(glassSurface(18));librarySearch.setPadding(dp(12),dp(9),dp(12),dp(9));librarySearch.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence v,int a,int c,int f){}public void onTextChanged(CharSequence v,int a,int before,int count){if(visible&&localTab()){ui.removeCallbacks(filterLibrary);ui.postDelayed(filterLibrary,90);}}public void afterTextChanged(android.text.Editable e){}});librarySearch.setMinHeight(dp(46));LinearLayout tools=row();weighted(tools,fullButton("Organize",this::organize,false));weighted(tools,fullButton("+ Group",()->new RelayDialog(this).setTitle("Create group").setItems(new String[]{"Playlist","Folder"},(d,i)->newGroup(i==0?"playlists":"folder",null)).show(),false));weighted(tools,fullButton("Scan phone",this::scanDeviceMusic,false));tools.setPadding(0,dp(3),0,dp(5));
        for(int k=0;k<tools.getChildCount();k++){Button opt=(Button)tools.getChildAt(k);opt.setSingleLine(true);opt.setPadding(dp(3),0,dp(3),0);opt.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
        if(smallHeight()){
            while(tools.getChildCount()>0){View opt=tools.getChildAt(0);tools.removeView(opt);filters.addView(opt,new LinearLayout.LayoutParams(-2,-2));}
            filters.addView(fullButton("Storage",()->fullHeader.getChildAt(0).performClick(),false));
        }else fullLibrary.addView(tools);root.addView(fullLibrary);
        fullDevices=col();LinearLayout deviceCard=col();deviceCard.setBackground(glassSurface(20));inset(deviceCard,12);deviceCard.addView(heading("Your computer",21));deviceCard.addView(text("Connect your computer to transfer music over Wi-Fi or USB.",13,SLATE));gap(deviceCard,8);LinearLayout connect=row();weighted(connect,fullButton("Connect",this::wifiDialog,false));weighted(connect,fullButton("Sync music",this::syncAudio,true));deviceCard.addView(connect);LinearLayout other=row();weighted(other,fullButton("Choose songs",this::selectSharedSongs,false));weighted(other,fullButton("Nearby setup",this::receiveDialog,false));deviceCard.addView(other);fullDevices.addView(deviceCard);root.addView(fullDevices);
        status=text("Standalone music • PC sync is optional.",12,SLATE);status.setPadding(dp(4),dp(3),dp(4),dp(3));status.setMaxLines(1);status.setEllipsize(android.text.TextUtils.TruncateAt.END);status.setOnClickListener(v->new RelayDialog(this).setTitle("Status").setMessage(status.getText()).setPositiveButton("Done",null).show());root.addView(status);downloadQueueButton=btn("Downloads",this::showDownloads);downloadQueueButton.setVisibility(View.GONE);root.addView(downloadQueueButton);transferMeter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);transferMeter.setMax(1000);transferMeter.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));transferMeter.setVisibility(View.GONE);root.addView(transferMeter,new LinearLayout.LayoutParams(-1,dp(7)));
        transfers=new ListView(this);transfers.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));transfers.setDividerHeight(dp(8));
        transfers.setAdapter(transferRows);transfers.setVisibility(View.GONE);root.addView(transfers,new LinearLayout.LayoutParams(-1,0,1));
        list=trackViewport();list.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));list.setDividerHeight(dp(6));list.setCacheColorHint(Color.TRANSPARENT);list.setSelector(android.R.color.transparent);adapter=new TrackAdapter();list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));addResultControls();largeNowTitle=heading("Nothing playing",25);largeNowTitle.setGravity(Gravity.START);largeNowTitle.setMaxLines(2);largeNowTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);largeNowTitle.setPadding(dp(8),dp(4),dp(8),dp(4));largeNowTitle.setVisibility(View.GONE);fullArtist=text("",15,SLATE);fullArtist.setGravity(Gravity.START);fullArtist.setMaxLines(2);fullArtist.setEllipsize(android.text.TextUtils.TruncateAt.END);fullArtist.setVisibility(View.GONE);spectrum=new RelaySpectrum(this,lib);spectrum.useCovers(covers);spectrum.onLightChanged(()->{if(visualPage&&root.getBackground()!=null)root.getBackground().invalidateSelf();if(inlineLyric!=null){float beat=visualPage&&!lib.prefs.getBoolean("reduceMotion",false)&&android.animation.ValueAnimator.areAnimatorsEnabled()?spectrum.lightPulse():0;inlineLyric.setScaleX(1f+.023f*beat);inlineLyric.setScaleY(1f+.023f*beat);}});spectrum.setClipBounds(null);installSwipes();root.addView(spectrum,new LinearLayout.LayoutParams(-1,0,1));inlineLyric=text("",22,lightAppearance?TEXT:Color.WHITE);inlineLyric.setTypeface(LYRIC_HEAVY);inlineLyric.setLetterSpacing(-.02f);inlineLyric.setShadowLayer(lightAppearance?0:dp(3),0,dp(1),0x88000000);inlineLyric.setGravity(Gravity.CENTER);inlineLyric.setMaxLines(4);inlineLyric.setEllipsize(android.text.TextUtils.TruncateAt.END);inlineLyric.setPadding(dp(12),dp(10),dp(12),dp(8));inlineLyric.setVisibility(View.GONE);root.addView(inlineLyric,new LinearLayout.LayoutParams(-1,-2));inlineLyricNext=text("",13,SLATE);inlineLyricNext.setGravity(Gravity.CENTER);inlineLyricNext.setMaxLines(1);inlineLyricNext.setEllipsize(android.text.TextUtils.TruncateAt.END);inlineLyricNext.setPadding(dp(10),0,dp(10),dp(5));inlineLyricNext.setVisibility(View.GONE);root.addView(inlineLyricNext,new LinearLayout.LayoutParams(-1,-2));setupReader();
        player=col();inset(player,8);player.setBackground(glassSurface(22));LinearLayout identity=row();fullIdentity=identity;fullArt=new ImageView(this);fullArt.setScaleType(ImageView.ScaleType.CENTER_CROP);fullArt.setOnClickListener(v->{if(!visualPage)toggleVisual();readLyrics(true);});fullArt.setBackground(fullShape(palette(0xff30443e,0xffdbe9e3),11));fullArt.setClipToOutline(true);fullArt.setImageResource(R.drawable.relay_icon);identity.addView(fullArt,new LinearLayout.LayoutParams(dp(50),dp(50)));LinearLayout details=col();details.setPadding(dp(10),0,dp(6),0);now=heading("Nothing playing",16);now.setMaxLines(2);now.setEllipsize(android.text.TextUtils.TruncateAt.END);details.addView(now);clock=text("0:00 / 0:00",12,SLATE);identity.addView(details,new LinearLayout.LayoutParams(0,-2,1));miniPlay=transportToggle(24);identity.addView(miniPlay,new LinearLayout.LayoutParams(dp(48),dp(48)));ImageButton miniNext=transportButton(R.drawable.relay_next,"Next track",()->command("next",0));identity.addView(miniNext,new LinearLayout.LayoutParams(dp(48),dp(48)));identity.setOnClickListener(v->{if(!visualPage)toggleVisual();});player.addView(identity);
        player.addView(largeNowTitle);fullArtist.setPadding(dp(8),0,dp(8),dp(3));player.addView(fullArtist);
        clock.setGravity(Gravity.START);
        seek=new SeekBar(this);seek.setMax(1000);seek.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));seek.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int v,boolean user){}public void onStartTrackingTouch(SeekBar s){dragging=true;}public void onStopTrackingTouch(SeekBar s){dragging=false;command("seek",TimelineMath.target(PlaybackService.duration,s.getProgress(),s.getMax()));}});player.addView(seek,new LinearLayout.LayoutParams(-1,dp(32)));clockRow=row();clockRow.setPadding(dp(12),0,dp(12),dp(4));
        clockRow.addView(clock,new LinearLayout.LayoutParams(0,-2,1));endClock=text("",12,SLATE);
        clockRow.addView(endClock);player.addView(clockRow);LinearLayout controls=row();fullTransport=controls;
        controls.setBaselineAligned(false);
        orderButton=transportAction(controls,R.drawable.relay_order,"Shuffle upcoming songs",this::toggleOrder);
        orderStyle();
        transportAction(controls,R.drawable.relay_previous,"Previous track",()->command("previous",0));
        nowPlay=transportToggle(30);
        controls.addView(nowPlay,new LinearLayout.LayoutParams(dp(56),dp(56)));
        transportAction(controls,R.drawable.relay_next,"Next track",()->command("next",0));
        repeatButton=transportAction(controls,R.drawable.relay_repeat,"Repeat one",this::toggleRepeat);
        updateRepeat();
        player.addView(controls);fullStudioToggle=fullButton("More  ▾",this::mobilePlayerMore,false);LinearLayout.LayoutParams moreSpace=new LinearLayout.LayoutParams(-1,-2);moreSpace.topMargin=dp(8);moreSpace.bottomMargin=dp(8);nowOptions=row();nowOptions.setGravity(Gravity.CENTER);
        Button shuffle=fullButton("Lyrics",()->readLyrics(!readingLyrics),false);lyricsControl=shuffle;
        Button upNext=fullButton("Up next",this::nextPage,false);
        Button stopButton=fullButton("■",()->{command("stop",0);if(visualPage)toggleVisual();},false);stopButton.setContentDescription("Stop playing");
        for(Button action:new Button[]{shuffle,fullStudioToggle,upNext,stopButton}){
            action.setTextSize(getResources().getConfiguration().screenWidthDp<355?11:13);action.setPadding(dp(2),0,dp(2),0);
            action.setSingleLine(true);action.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(action!=stopButton)action.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            nowOptions.addView(action,action==stopButton?new LinearLayout.LayoutParams(dp(44),dp(46)):new LinearLayout.LayoutParams(0,dp(46),action==fullStudioToggle?1.55f:1f));
        }
        nowOptions.setBackground(glassSurface(16));player.addView(nowOptions,moreSpace);
        fullVolume=col();LinearLayout gainRow=row();TextView vl=text("Volume "+lib.prefs.getInt("volumePercent",100)+"%",12,SLATE);gainRow.addView(vl);SeekBar gain=new SeekBar(this);songVolumeSlider=gain;gain.setMax(200);gain.setProgress(lib.prefs.getInt("volumePercent",100));gain.setProgressTintList(android.content.res.ColorStateList.valueOf(MINT));gain.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));gainRow.addView(gain,new LinearLayout.LayoutParams(0,dp(36),1));gain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){vl.setText("Volume "+p+"%");if(user){lib.prefs.edit().putInt("volumePercent",p).apply();command("volume",p);}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});fullVolume.addView(gainRow);player.addView(fullVolume);LinearLayout speedRow=row();TextView speedLabel=text(String.format(java.util.Locale.ROOT,"Speed %.2f×",lib.prefs.getInt("speedPercent",100)/100f),12,SLATE);speedRow.addView(speedLabel);SeekBar speedSlider=new SeekBar(this);songSpeedSlider=speedSlider;speedSlider.setMax(30);speedSlider.setProgress(Math.max(0,Math.min(30,(lib.prefs.getInt("speedPercent",100)-50)/5)));android.graphics.drawable.GradientDrawable speedGradient=new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff8594ff,0xffa8f5d1,0xfff8ad79});speedGradient.setCornerRadius(dp(5));speedGradient.setSize(dp(200),dp(7));speedSlider.setProgressDrawable(speedGradient);speedSlider.setThumbTintList(android.content.res.ColorStateList.valueOf(MINT));speedSlider.setContentDescription("Playback speed, 0.5 to 2 times");speedRow.addView(speedSlider,new LinearLayout.LayoutParams(0,dp(38),1));speedSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){int percent=50+p*5;speedLabel.setText(String.format(java.util.Locale.ROOT,"Speed %.2f×",percent/100f));if(user){lib.prefs.edit().putInt("speedPercent",percent).apply();if(!speedDragging)command("speed",percent);}}public void onStartTrackingTouch(SeekBar b){speedDragging=true;}public void onStopTrackingTouch(SeekBar b){speedDragging=false;command("speed",50+b.getProgress()*5);}});fullVolume.addView(speedRow,new LinearLayout.LayoutParams(-1,-2));Button pitchMode=fullButton(SpeedPolicy.label(lib.prefs.getInt("speedMode",0)),()->{},false);songPitchButton=pitchMode;pitchMode.setContentDescription("Slowdown pitch mode");pitchMode.setOnClickListener(v->new RelayDialog(this).setTitle("Speed mode").setSingleChoiceItems(new String[]{"Auto — Smooth below 1×","Original pitch","Smooth — pitch follows speed"},SpeedPolicy.mode(lib.prefs.getInt("speedMode",0)),(d,which)->{lib.prefs.edit().putInt("speedMode",which).apply();pitchMode.setText(SpeedPolicy.label(which));command("speed",lib.prefs.getInt("speedPercent",100));d.dismiss();}).setNegativeButton("Cancel",null).show());fullVolume.addView(pitchMode);fullVolume.setOrientation(LinearLayout.VERTICAL);LinearLayout.LayoutParams playerSpace=new LinearLayout.LayoutParams(-1,-2);playerSpace.topMargin=dp(6);root.addView(player,playerSpace);playingBreathingRoom=new View(this);root.addView(playingBreathingRoom,new LinearLayout.LayoutParams(1,0));
        fullNav=row();fullNav.setBackground(glassSurface(20));fullNav.setPadding(dp(4),dp(2),dp(4),dp(2));fullTab("discover","Discover",this::showFullDiscover);fullTab("library","Library",()->showFullLibrary(lastLibraryTab.equals("saved")?"all":lastLibraryTab));fullTab("downloads","Downloads",this::openTransfers);fullTab("devices","Devices",this::showFullDevices);LinearLayout.LayoutParams tabsLayout=new LinearLayout.LayoutParams(-1,-2);tabsLayout.topMargin=dp(6);root.addView(fullNav,tabsLayout);tab="discover";updateVisual();
    }
    void spinDialog(){
        int[] speeds={0,25,50,75,100,125,150,200,300,400,600,800,1200};
        int active=lib.prefs.getBoolean("spin",true)?lib.prefs.getInt("turnSpeed",100):0,selected=0;
        for(int i=0;i<speeds.length;i++)if(speeds[i]==active)selected=i;
        new RelayDialog(this).setTitle("Artwork rotation").setSingleChoiceItems(new String[]{"Off","0.25×","0.5×","0.75×","1×  ·  24 seconds","1.25×","1.5×","2×","3×","4×","6×","8×","12×"},selected,(d,i)->{
            lib.prefs.edit().putBoolean("spin",i!=0).putInt("turnSpeed",speeds[i]).apply();if(spectrum!=null)spectrum.invalidate();d.dismiss();
        }).show();
    }
    void visualQualityDialog(){String[] modes={"Auto (adaptive)","High (60 fps)","Balanced (45 fps)","Performance (30 fps)"};new RelayDialog(this).setTitle("Visualizer quality").setSingleChoiceItems(modes,Math.max(0,Math.min(3,lib.prefs.getInt("visualQuality",0))),(d,i)->{lib.prefs.edit().putInt("visualQuality",i).apply();if(spectrum!=null)spectrum.invalidate();d.dismiss();}).setNegativeButton("Cancel",null).show();}
    void visualDelayDialog(){LinearLayout content=col();inset(content,20);TextView label=text("",16,TEXT);content.addView(label);SeekBar bar=new SeekBar(this);bar.setMax(70);bar.setProgress((lib.prefs.getInt("visualDelayMs",0)+200)/10);content.addView(bar);label.setText("Visual delay: "+(bar.getProgress()*10-200)+" ms");bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean user){label.setText("Visual delay: "+(value*10-200)+" ms");if(user)lib.prefs.edit().putInt("visualDelayMs",value*10-200).apply();}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});new RelayDialog(this).setTitle("Audio / visual sync").setMessage("Positive delays move visuals later, for example with Bluetooth headphones. Start at 0 ms.").setView(content).setPositiveButton("Done",null).setNeutralButton("Reset",(d,i)->lib.prefs.edit().putInt("visualDelayMs",0).apply()).show();}
    void visualStyleDialog(){new RelayDialog(this).setTitle("Visualizer style").setSingleChoiceItems(RelaySpectrum.STYLES,RelaySpectrum.menuStyle(lib),(d,i)->{if(spectrum!=null)spectrum.setStyle(i>=2?i+1:i);d.dismiss();}).setNegativeButton("Cancel",null).show();}
    void reduceMotionDialog(){new RelayDialog(this).setTitle("Reduce motion").setMessage("Use simpler spectrum and lyric animation. System motion settings are respected too.").setPositiveButton("Turn on",(d,i)->{lib.prefs.edit().putBoolean("reduceMotion",true).apply();if(spectrum!=null)spectrum.invalidate();}).setNeutralButton("Turn off",(d,i)->{lib.prefs.edit().putBoolean("reduceMotion",false).apply();if(spectrum!=null)spectrum.invalidate();}).setNegativeButton("Cancel",null).show();}
    void visualIntensityDialog(){LinearLayout content=col();inset(content,20);TextView label=text("Intensity",16,TEXT);content.addView(label);SeekBar bar=new SeekBar(this);bar.setMax(30);bar.setProgress((lib.prefs.getInt("visualIntensity",135)-50)/5);bar.setContentDescription("Visualizer intensity, 0.5 to 2 times");content.addView(bar);label.setText(String.format(Locale.ROOT,"Intensity %.2f×",(50+bar.getProgress()*5)/100f));bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int value,boolean user){int amount=50+value*5;label.setText(String.format(Locale.ROOT,"Intensity %.2f×",amount/100f));if(user){lib.prefs.edit().putInt("visualIntensity",amount).apply();if(spectrum!=null)spectrum.invalidate();}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});new RelayDialog(this).setTitle("Visualizer intensity").setView(content).setPositiveButton("Done",null).show();}
    private boolean readingLyrics;
    private LinearLayout reader;
    private ListView verses;
    private int highlighted=-2;
    private boolean snapVerse=true,followVerse=true;
    private Button liveVerse;
    private void followCurrentVerse(){
        followVerse=true;snapVerse=true;
        liveVerse.setText("● Live");
        updateInlineLyrics();
    }
    private String shownId="",shownValue="";
    private final ArrayList<String> lines=new ArrayList<>();
    private void setupReader(){
        reader=col();
        reader.setVisibility(View.GONE);
        LinearLayout controls=row();
        weighted(controls,fullButton("Visualizer",()->readLyrics(false),false));
        liveVerse=fullButton("● Live",this::followCurrentVerse,false);
        liveVerse.setContentDescription("Jump to live lyrics");
        weighted(controls,liveVerse);
        weighted(controls,fullButton("Edit lyrics",this::lyricsDialog,false));
        for(int i=0;i<controls.getChildCount();i++){
            Button b=(Button)controls.getChildAt(i);b.setPadding(dp(2),0,dp(2),0);
            b.setSingleLine(true);b.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        reader.addView(controls);
        verses=trackViewport();
        verses.setDivider(null);
        verses.setSelector(android.R.color.transparent);
        verses.setAdapter(new BaseAdapter(){
            public int getCount(){return lines.size();}
            public Object getItem(int i){return lines.get(i);}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                VerseView v=recycled==null?new VerseView():(VerseView)recycled;
                v.bind(lines.get(i),i==highlighted,!lyricCues.isEmpty());
                return v;
            }
        });
        verses.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScroll(AbsListView view,int first,int count,int total){}
            public void onScrollStateChanged(AbsListView view,int state){
                if(state==SCROLL_STATE_TOUCH_SCROLL&&readingLyrics&&!lyricCues.isEmpty()){
                    followVerse=false;liveVerse.setText("Go live");
                }
            }
        });
        verses.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(readingLyrics&&followVerse&&b>t&&(b-t!=ob-ot||r-l!=or-ol)){
                snapVerse=true;verses.post(()->{if(!closed&&readingLyrics&&followVerse)updateInlineLyrics();});
            }
        });
        verses.setOnItemClickListener((parent,v,i,rowId)->{
            if(i<lyricCues.size()&&shownId.equals(PlaybackService.currentId)&&shownValue.equals(lyricSource)&&PlaybackService.duration>0){
                followVerse=true;snapVerse=true;liveVerse.setText("● Live");
                command("seek",(int)Math.min(PlaybackService.duration,Math.max(0,lyricCues.get(i).at*1000+lyricShift(PlaybackService.currentId))));
            }
        });
        reader.addView(verses,new LinearLayout.LayoutParams(-1,0,1));
        root.addView(reader,new LinearLayout.LayoutParams(-1,0,1));
        inlineLyric.setOnClickListener(v->readLyrics(true));
        inlineLyricNext.setOnClickListener(v->readLyrics(true));
    }
    private static final Typeface LYRIC_HEAVY=Build.VERSION.SDK_INT>=28
        ?Typeface.create(Typeface.DEFAULT,900,false):Typeface.create("sans-serif-black",Typeface.NORMAL);
    private static final Typeface LYRIC_NORMAL=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private final class VerseView extends TextView {
        final android.graphics.Paint marker=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        VerseView(){
            super(MainActivity.this);
            marker.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            marker.setStrokeWidth(dp(3));
            setIncludeFontPadding(true);
            setLineSpacing(dp(1),1);
        }
        void bind(String line,boolean current,boolean timed){
            setActivated(current);
            setTypeface(current?LYRIC_HEAVY:LYRIC_NORMAL);
            setTextSize(current?26:21);
            setLetterSpacing(current?-.022f:0);
            setTextColor(current?blend(lightAppearance?TEXT:Color.WHITE,themedAccent,.22f):timed?SLATE:TEXT);
            setPaddingRelative(dp(timed?36:14),dp(10),dp(14),dp(10));
            setText(line);
        }
        @Override protected void onDraw(android.graphics.Canvas c){
            super.onDraw(c);
            if(!isActivated())return;
            marker.setColor(themedAccent);
            float x=getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?getWidth()-dp(19):dp(19);
            float y=getHeight()*.5f;
            c.drawLine(x-dp(5),y-dp(4),x-dp(5),y+dp(4),marker);
            c.drawLine(x,y-dp(10),x,y+dp(10),marker);
            c.drawLine(x+dp(5),y-dp(6),x+dp(5),y+dp(6),marker);
        }
    }
    private void readLyrics(boolean open){
        if(open&&PlaybackService.currentId.isEmpty()){note("Play a track first");return;}
        if(open)lib.prefs.edit().putBoolean("showLyrics",true).apply();
        readingLyrics=open;
        followVerse=true;snapVerse=true;liveVerse.setText("● Live");
        highlighted=-2;
        updateVisual();
    }
    private void renderReader(String id,String value,int index){
        hideInlineLyrics();
        boolean changed=!shownId.equals(id)||!shownValue.equals(value);
        if(!changed&&highlighted==index&&!snapVerse)return;
        boolean jump=snapVerse||changed||highlighted<0||Math.abs(index-highlighted)>1;
        snapVerse=false;
        if(changed){followVerse=true;liveVerse.setText("● Live");}
        liveVerse.setVisibility(lyricCues.isEmpty()?View.GONE:View.VISIBLE);
        if(changed){
            shownId=id;shownValue=value;lines.clear();
            if(value.isEmpty())lines.add("No lyrics yet. Use Edit lyrics to get captions or add your own.");
            else if(!lyricCues.isEmpty())for(LyricCue cue:lyricCues)lines.add(cue.text);
            else for(String line:value.split("\r?\n"))if(!line.trim().isEmpty())lines.add(line.trim());
        }
        highlighted=index;
        ((BaseAdapter)verses.getAdapter()).notifyDataSetChanged();
        if(!followVerse)return;
        if(index<0)verses.setSelection(0);
        else verses.post(()->{
            if(closed||!followVerse||!readingLyrics||index!=highlighted||!shownId.equals(id)||!shownValue.equals(value)||verses.getHeight()==0)return;
            int y=Math.max(0,verses.getHeight()/2-dp(32));
            if(jump||lib.prefs.getBoolean("reduceMotion",false)||!android.animation.ValueAnimator.areAnimatorsEnabled())verses.setSelectionFromTop(index,y);
            else verses.smoothScrollToPositionFromTop(index,y,200);
        });
    }
    void mobilePlayerMore(){new RelayDialog(this).setTitle("Now playing").setItems(new String[]{"Sound controls","8D sound & reverb","Edit lyrics","Add to playlist / folder","Save song settings","Reset song settings","Repeat one","Stop","Mini player","Visualizer · "+RelaySpectrum.STYLES[RelaySpectrum.menuStyle(lib)],"Visualizer intensity",lib.prefs.getBoolean("showLyrics",true)?"Hide lyrics":"Show lyrics",readingLyrics?"Show visualizer":"Full lyrics","Up next","Shuffle upcoming","Separate vocals & instrumental","Back 30 seconds","Forward 30 seconds"},(d,i)->{switch(i){case 0:showSoundControls();break;case 1:effectsDialog();break;case 2:lyricsDialog();break;case 3:if(lib.has(PlaybackService.currentId))trackActions(PlaybackService.currentId);else note("Save the track before organizing it");break;case 4:saveSongSound();break;case 5:resetSongSound();break;case 6:toggleRepeat();break;case 7:command("stop",0);break;case 8:miniPlayer();break;case 9:visualStyleDialog();break;case 10:visualIntensityDialog();break;case 11:toggleLyricsVisibility();break;case 12:readLyrics(!readingLyrics);break;case 13:nextPage();break;case 14:shuffleUpcoming();break;case 15:splitSong(PlaybackService.currentId);break;case 16:command("back",0);break;case 17:command("forward",0);break;}}).setNegativeButton("Close",null).show();}
    void onlinePreference(){new RelayDialog(this).setTitle("Online playback preference").setSingleChoiceItems(new String[]{"Auto — quick video in Relay","Audio — normal Relay player"},lib.prefs.getBoolean("quickVideo",false)?0:1,(d,i)->{lib.prefs.edit().putBoolean("quickVideo",i==0).apply();d.dismiss();render();}).setNegativeButton("Cancel",null).show();}
    void downloadPreference(){new RelayDialog(this).setTitle("Download quality").setSingleChoiceItems(new String[]{"Original — best available compatible audio","Fast / smaller — prefer up to 96 kbps"},lib.prefs.getBoolean("fastDownload",false)?1:0,(d,i)->{lib.prefs.edit().putBoolean("fastDownload",i==1).apply();d.dismiss();}).setNegativeButton("Cancel",null).show();}
    void fullSettings(){settingsPanel();}
    void liteSettings(){settingsPanel();}
    private AlertDialog settingsDialog;
    void settingsRows(LinearLayout body,String[] labels,Runnable[] actions){
        LinearLayout card=col();inset(card,2);
        for(int i=0;i<labels.length;i++){final Runnable action=actions[i];Button b=fullButton(labels[i]+"  ›",()->{if(settingsDialog!=null)settingsDialog.dismiss();action.run();},false);b.setBackground(glassSurface(15));b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setTextSize(15);b.setSingleLine(false);b.setPadding(dp(12),dp(10),dp(10),dp(10));
            LinearLayout.LayoutParams opt=new LinearLayout.LayoutParams(-1,-2);opt.bottomMargin=dp(8);card.addView(b,opt);}body.addView(card);
    }
    final class MenuGroup implements Runnable {
        final String title; final String[] labels; final Runnable[] actions;
        MenuGroup(String title,String[] labels,Runnable[] actions){this.title=title;this.labels=labels;this.actions=actions;}
        public void run(){settingsMenu(title,labels,actions,false);}
    }
    static boolean settingMatches(String label,String query){
        String key=label.toLowerCase(Locale.ROOT);
        if(key.contains("profile"))key+=" name snow winter glass quick start";
        if(key.contains("storage"))key+=" sd card location save folder";
        if(key.contains("8d"))key+=" spatial panning rotation depth stereo headphones effects";
        if(key.contains("theme"))key+=" colour dark light";
        if(key.contains("visualizer style"))key+=" visualiser halo orbit bass spectrum bars";
        if(key.contains("pulse"))key+=" beat lights background colour color";
        if(key.contains("ai lyrics"))key+=" whisper generate transcription";
        if(key.contains("lyrics"))key+=" captions subtitles";
        if(key.contains("audio output"))key+=" speaker headphones bluetooth";
        for(String word:query.toLowerCase(Locale.ROOT).trim().split(" +"))if(!key.contains(word))return false;
        return true;
    }
    void settingsMenu(String title,String[] labels,Runnable[] actions,boolean main){
        ScrollView scroll=new ScrollView(this);LinearLayout body=col();inset(body,14);scroll.addView(body);
        LinearLayout wrapper=col();
        if(main){
            EditText find=new EditText(this);find.setSingleLine();find.setHint("Search settings");find.setGravity(Gravity.CENTER);find.setBackground(glassSurface(20));find.setMinHeight(dp(44));find.setTextColor(TEXT);find.setHintTextColor(SLATE);
            find.setPadding(dp(14),dp(10),dp(14),dp(10));find.setTextSize(15);find.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            find.setMinWidth(0);find.setMinimumWidth(0);find.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            wrapper.setFocusableInTouchMode(true);wrapper.requestFocus();LinearLayout.LayoutParams searchBox=new LinearLayout.LayoutParams(-1,-2);
            searchBox.setMargins(dp(16),dp(10),dp(16),dp(2));wrapper.addView(find,searchBox);
            find.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence c,int start,int count,int after){}
                public void onTextChanged(CharSequence c,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable e){
                    String query=e.toString().trim();body.removeAllViews();scroll.scrollTo(0,0);
                    if(query.isEmpty()){settingsRows(body,labels,actions);return;}
                    ArrayList<String> hits=new ArrayList<>();ArrayList<Runnable> links=new ArrayList<>();
                    for(int i=0;i<labels.length;i++){
                        if(settingMatches(labels[i],query)){hits.add(labels[i]);links.add(actions[i]);}
                        if(actions[i] instanceof MenuGroup){
                            MenuGroup g=(MenuGroup)actions[i];
                            for(int j=0;j<g.labels.length;j++)if(settingMatches(g.title+" "+g.labels[j],query)){
                                hits.add(g.labels[j]);links.add(g.actions[j]);
                            }
                        }
                    }
                    if(hits.isEmpty())body.addView(text("No matching settings",15,SLATE));
                    else settingsRows(body,hits.toArray(new String[0]),links.toArray(new Runnable[0]));
                }
            });
        }
        wrapper.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));settingsRows(body,labels,actions);
        AlertDialog.Builder builder=new RelayDialog(this).setTitle("Relay  ·  "+title).setView(wrapper).setPositiveButton("Done",null);
        if(!main)builder.setNegativeButton("Back",(d,w)->settingsPanel());settingsDialog=builder.show();
    }
    private void splitSong(String id){
        if(!speechLoading.isEmpty()){note("Finish AI lyrics first to free memory.");return;}
        Intent split=new Intent(this,StemActivity.class).putExtra("light",lightAppearance).putExtra("accent",themedAccent);
        if(id!=null&&!id.isEmpty()&&lib.has(id)){
            Uri uri=DeviceMusic.isDevice(id)?DeviceMusic.uri(id):Uri.fromFile(lib.audio(id));
            split.putExtra("source",uri.toString()).putExtra("title",lib.get(id).optString("title","Saved audio"));
        }
        startActivityForResult(split,1610);
    }
    void autoUpdates(){
        SharedPreferences p=InstallJournal.prefs(this);
        new RelayDialog(this).setTitle("Automatic updates").setSingleChoiceItems(
            new String[]{"Ask before updating","Update when idle on unmetered networks"},p.getBoolean("automatic",false)?1:0,(dialog,i)->{
                p.edit().putBoolean("automatic",i==1).apply();dialog.dismiss();
                if(i==1)note("Android may still ask you to confirm installation.");
            }).setNegativeButton("Close",null).show();
    }
    boolean canAutoUpdate(){
        android.net.ConnectivityManager cm=getSystemService(android.net.ConnectivityManager.class);
        return !busy&&!SyncService.running&&speechLoading.isEmpty()&&downloadsRunning==0&&!Standalone.transferBusy()
            &&PlaybackService.currentId.isEmpty()&&cm!=null&&!cm.isActiveNetworkMetered();
    }
    void settingsPanel(){ArrayList<String> labels=new ArrayList<>();ArrayList<Runnable> actions=new ArrayList<>();
        labels.add("Light / dark mode");actions.add(this::appearanceDialog);
        labels.add("Automatic updates");actions.add(this::autoUpdates);
        if(!PlaybackService.currentId.isEmpty()){labels.add("Stop playing");actions.add(()->command("stop",0));}
        labels.add("Your profile");actions.add(this::profilePage);
        labels.add("Separate audio · vocals & instrumental");actions.add(()->splitSong(PlaybackService.currentId));labels.add("Audio output");actions.add(this::audioOutputDialog);
        if(BuildConfig.FULL){labels.add("Up next · queue");actions.add(this::nextPage);labels.add("Grid or list");actions.add(this::switchTiles);labels.add("History");actions.add(()->showFullLibrary("recent"));}
        if(BuildConfig.FULL){labels.add("Playback");actions.add(new MenuGroup("Playback",new String[]{"Online playback","8D sound & reverb","Related music","Picture-in-picture","Track crossfade","Edit lyrics & AI lyrics"},new Runnable[]{this::onlinePreference,this::effectsDialog,this::relatedMusicSetting,this::miniPlayer,this::crossfadeDialog,this::lyricsDialog}));}
        else {labels.add("8D sound");actions.add(this::effectsDialog);}
        labels.add("Library");actions.add(new MenuGroup("Library",new String[]{"Offline storage","Import audio files","Shared music folder","Listening stats","Monthly Relay Replay"},new Runnable[]{this::storageDialog,this::importFile,this::sharedMusicDialog,this::listeningStatsDialog,this::replayDialog}));
        labels.add("Downloads & import");actions.add(BuildConfig.FULL?new MenuGroup("Downloads & import",new String[]{"Download quality","Import folder","Import playlists","Open music catalog"},new Runnable[]{this::downloadPreference,this::chooseMusicFolder,this::playlistImportDialog,this::catalogDialog}):new MenuGroup("Downloads & import",new String[]{"Open music catalog"},new Runnable[]{this::catalogDialog}));
        labels.add("Sync & transfer");actions.add(new MenuGroup("Sync & transfer",new String[]{"Connect to computer","Choose songs from computer","Sync all shared songs","USB / Bluetooth setup"},new Runnable[]{this::wifiDialog,this::selectSharedSongs,this::syncAudio,this::receiveDialog}));
        labels.add("Backup & updates");actions.add(new MenuGroup("Backup & updates",new String[]{"Check for updates","Back up music","Restore music backup"},new Runnable[]{this::checkAppUpdates,this::chooseLibraryBackup,this::openBundle}));
        if(BuildConfig.FULL){labels.add("Appearance");actions.add(new MenuGroup("Appearance",new String[]{"Color theme","Visualizer style","Visualizer intensity","Visualizer quality","Artwork rotation speed","Audio / visual sync","Reduce motion","Library beat pulse","Show / hide lyrics"},new Runnable[]{this::appearanceDialog,this::visualStyleDialog,this::visualIntensityDialog,this::visualQualityDialog,this::spinDialog,this::visualDelayDialog,this::reduceMotionDialog,this::pulsePreference,this::toggleLyricsVisibility}));}else{labels.add("Appearance");actions.add(this::appearanceDialog);}labels.add("Contributors");actions.add(this::contributorsDialog);if(BuildConfig.FULL){labels.add("Relay Studio");actions.add(()->StudioDialog.open(this,lib));}labels.add("Advanced");actions.add(advancedMenu());settingsMenu("Settings",labels.toArray(new String[0]),actions.toArray(new Runnable[0]),true);
    }
    MenuGroup advancedMenu(){ArrayList<String> labels=new ArrayList<>(Arrays.asList("Library diagnostics","Update diagnostics","Recover unindexed audio","Recovery help","Pause sync"));ArrayList<Runnable> actions=new ArrayList<>(Arrays.asList(this::libraryDiagnostics,this::updateDiagnostics,this::recoverLibrary,this::recoveryHelp,this::wifiDialog));if(BuildConfig.FULL){labels.add("Update media engine");actions.add(()->work(()->{note("Updating media engine…");note(Standalone.update(this));}));labels.add("YouTube video playback");actions.add(this::videoPreference);}return new MenuGroup("Advanced & diagnostics",labels.toArray(new String[0]),actions.toArray(new Runnable[0]));}
    void advancedSettingsPanel(){advancedMenu().run();}
    void relatedMusicSetting(){boolean enabled=lib.prefs.getBoolean("relatedMusic",true);new RelayDialog(this).setTitle("Related music").setSingleChoiceItems(new String[]{"Off","On"},enabled?1:0,(d,i)->{lib.prefs.edit().putBoolean("relatedMusic",i==1).apply();d.dismiss();updateFullPage();if(i==1){recommendations();preloadMix();}else{
            mixTicket++;warmingMix=false;readyMix=new JSONArray();mixTime=0;
            getSharedPreferences("discovery",0).edit().clear().apply();
            if(tab.equals("discover")){searchGeneration++;remote=new JSONArray();resultPage=0;render();}
        }}).setNegativeButton("Cancel",null).show();}
    void recoveryHelp(){new RelayDialog(this).setTitle("Recovery").setMessage("Android blocks older APK versions. Keep Relay installed to preserve your music. A recovery release built from the last working source with a higher version code and the same signing key can install over this version. Check for updates when a recovery release is available.").setPositiveButton("Check for updates",(d,w)->checkAppUpdates()).setNegativeButton("Close",null).show();}
    void replayDialog(){PlaybackService.flushListening();String[] months=ListeningStats.replayMonths(this),labels=new String[months.length];for(int i=0;i<months.length;i++)labels[i]=ListeningStats.monthLabel(months[i])+(ReplayRules.unlocked(months[i],ListeningStats.currentMonth())?"":" · upcoming");new RelayDialog(this).setTitle("Monthly Relay Replay").setItems(labels,(d,i)->showReplayStory(months[i])).setNegativeButton("Cancel",null).show();}
    void showReplayStory(String month){ArrayList<ListeningStats.Card> cards=ListeningStats.replayStory(this,month);int[] page={0};LinearLayout layout=col(),panel=col(),nav=row();layout.setPadding(dp(14),dp(8),dp(14),dp(14));panel.setPadding(dp(20),dp(20),dp(20),dp(20));ScrollView scroll=new ScrollView(this);scroll.addView(panel);layout.addView(scroll,new LinearLayout.LayoutParams(-1,dp(Math.min(390,Math.max(180,getResources().getDisplayMetrics().heightPixels*0.48f/getResources().getDisplayMetrics().density)))));layout.addView(nav);TextView progress=text("",12,MUTED);Button prev=btn("Previous",()->{}),next=btn("Next",()->{});weighted(nav,prev);weighted(nav,progress);weighted(nav,next);progress.setGravity(Gravity.CENTER);int[][] palettes={{0xff3c726b,0xff172c33},{0xff675187,0xff26223d},{0xff805c40,0xff302733}};Runnable draw=()->{ListeningStats.Card c=cards.get(page[0]);panel.removeAllViews();GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,palettes[page[0]%3]);g.setCornerRadius(dp(20));panel.setBackground(g);TextView kicker=text("RELAY REPLAY · "+c.kicker,12,0xff96efd1);kicker.setLetterSpacing(.08f);panel.addView(kicker);TextView title=text(c.title,30,0xffedf1f7);title.setTypeface(null,Typeface.BOLD);title.setPadding(0,dp(20),0,dp(14));panel.addView(title);if(!c.body.isEmpty()){TextView body=text(c.body,17,0xffedf1f7);body.setPadding(0,0,0,dp(14));panel.addView(body);}if(!c.detail.isEmpty())panel.addView(text(c.detail,14,0xffd1dde5));progress.setText((page[0]+1)+" / "+cards.size());prev.setEnabled(page[0]>0);next.setText(page[0]==cards.size()-1?"Replay again":"Next");nav.setVisibility(cards.size()>1?View.VISIBLE:View.GONE);scroll.scrollTo(0,0);};prev.setOnClickListener(v->{if(page[0]>0){page[0]--;draw.run();}});next.setOnClickListener(v->{page[0]=(page[0]+1)%cards.size();draw.run();});draw.run();new RelayDialog(this).setTitle(ListeningStats.monthLabel(month)).setView(layout).setPositiveButton("Close",null).show();}

    void crossfadeDialog(){String[] choices={"Off","1 second","2 seconds","3 seconds","5 seconds","8 seconds","12 seconds"};int[] seconds={0,1,2,3,5,8,12};int current=lib.prefs.getInt("crossfadeSeconds",3),selected=3;for(int i=0;i<seconds.length;i++)if(seconds[i]==current)selected=i;new RelayDialog(this).setTitle("Track crossfade · saved music").setSingleChoiceItems(choices,selected,(d,i)->{lib.prefs.edit().putInt("crossfadeSeconds",seconds[i]).apply();d.dismiss();}).setNegativeButton("Cancel",null).show();}
    int dashboardAccent(){return themedAccent;}
    void contributorsDialog(){new RelayDialog(this).setTitle("Contributors").setMessage("Victor Jiao — project creator & development\n\nIsrael Samson — testing and feedback").setPositiveButton("Close",null).show();}
    void listeningStatsDialog(){PlaybackService.flushListening();ListeningDashboard.show(this);}
    void libraryDiagnostics(){new RelayDialog(this).setTitle("Library diagnostics").setMessage("Relay "+BuildConfig.VERSION_NAME+"\nStored tracks: "+lib.saved().size()+"\nAudio files on disk: "+lib.physicalCount()+"\nAudio bytes: "+lib.used()+"\nList rows: "+adapter.rows.size()+"\nList height: "+list.getHeight()+" px\nView: "+tab).setPositiveButton("OK",null).show();}
    void sharedMusicDialog(){String saved=lib.prefs.getString("sharedMusicFolder","");new RelayDialog(this).setTitle("Shared music folder").setMessage("Choose the Music folder once. Relay creates its own Relay folder automatically and verifies saved copies. New saves are copied automatically. Private originals stay in Relay. Shared copies remain independent; use the ZIP backup for metadata and playlists.\n\n"+lib.prefs.getString("sharedMusicStatus","No shared folder selected")).setPositiveButton("Choose folder",(d,w)->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,80);}).setNeutralButton("Copy again",(d,w)->{if(saved.isEmpty()){note("Choose a shared folder first");return;}work(()->note("Verified "+SharedMusic.exportAll(lib,Uri.parse(saved))+" shared tracks"));}).setNegativeButton("Disable copying",(d,w)->lib.prefs.edit().remove("sharedMusicFolder").putString("sharedMusicStatus","Automatic copying disabled; shared files kept").apply()).show();}
    void chooseLibraryBackup(){Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Relay-music-backup-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+".zip");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);startActivityForResult(i,61);}
    void recoverLibrary(){work(()->{int n=lib.recoverOrphans();lib.checkpoint();ui.post(()->{tab="saved";render();});note("Recovered "+n+" audio files");});}
    boolean prepareForUpdate(){if(busy||SyncService.running||Standalone.transferBusy())return false;onlineGeneration++;searchGeneration++;command("stop",0);return true;}
    void updateDiagnostics(){new RelayDialog(this).setTitle("Update diagnostics").setMessage("Android "+Build.VERSION.RELEASE+" • "+Build.MANUFACTURER+" "+Build.MODEL+"\nLast stage: "+InstallJournal.status(this)+"\nFree storage: "+mb(getCacheDir().getUsableSpace())).setPositiveButton("OK",null).show();}
    void videoPreference(){new RelayDialog(this).setTitle("YouTube playback").setSingleChoiceItems(new String[]{"Auto — play in Relay (default)","Official YouTube app / browser"},lib.prefs.getBoolean("externalYouTube",false)?1:0,(d,i)->{lib.prefs.edit().putBoolean("externalYouTube",i==1).apply();d.dismiss();}).setNegativeButton("Cancel",null).show();}
    void catalogDialog(){EditText q=new EditText(this);q.setSingleLine(true);q.setHint("Search openly licensed music");if(search!=null)q.setText(search.getText());new RelayDialog(this).setTitle("Open music catalog").setView(q).setPositiveButton("Search",(d,w)->{String term=q.getText().toString().trim();if(term.isEmpty()||term.length()>200){note("Enter 1–200 characters");return;}note("Searching open music…");searchIO.execute(()->{try{JSONArray results=OpenMusic.search(term);ui.post(()->{if(closed||!visible)return;String[] labels=new String[results.length()];for(int i=0;i<labels.length;i++){JSONObject r=results.optJSONObject(i);labels[i]=r.optString("title")+" — "+r.optString("creator")+" ["+r.optString("license")+"]";}new RelayDialog(this).setTitle(labels.length==0?"No open music found":"Open music results").setItems(labels,(x,i)->catalogTrack(results.optJSONObject(i))).setNegativeButton("Close",null).show();note(labels.length+" open music results");});}catch(Exception e){error(e);}});}).setNeutralButton("Browse Openverse",(d,w)->openExternal("https://openverse.org/search/audio?q="+Uri.encode(q.getText().toString()))).setNegativeButton("Cancel",null).show();}
    void openExternal(String url){try{if(!OpenMusic.https(url))throw new IOException("Invalid HTTPS link");startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){error(e);}}
    void catalogTrack(JSONObject r){String title=r.optString("title","Open music");new RelayDialog(this).setTitle(title).setMessage(r.optString("creator")+"\nLicense: "+r.optString("license")+"\n"+r.optString("license_url")+"\nCheck the original source and license before saving.").setPositiveButton("Open source",(d,w)->openExternal(r.optString("foreign_landing_url"))).setNeutralButton("Save audio",(d,w)->new RelayDialog(this).setTitle("Save licensed audio").setMessage("Confirm the original source permits this download.").setPositiveButton("Save",(x,y)->work(()->{String id="openverse-"+r.optString("id");if(lib.has(id)){note("Already saved");return;}File part=lib.temp();try{OpenMusic.save(r,part,lib.budget()-lib.used());JSONObject track=obj("id",id,"title",title,"artist",r.optString("creator","Unknown artist"),"license",r.optString("license"),"license_url",r.optString("license_url"),"source",r.optString("foreign_landing_url"));lib.commit(track,part,false);note("Saved • "+title);ui.post(()->{if(BuildConfig.FULL)openUnfilteredLibrary("saved");else {tab="saved";render();}});}finally{part.delete();}})).setNegativeButton("Cancel",null).show()).setNegativeButton("Close",null).show();}
    volatile boolean playlistPaused=false;
    void playlistImportDialog(){if(!BuildConfig.FULL)return;String raw=lib.prefs.getString("playlistImportQueue","");String message="Import Spotify JSON, CSV or extended M3U metadata. Exact matches only; no subscription audio extraction.";try{JSONArray lists=new JSONArray(raw);StringBuilder b=new StringBuilder();for(int i=0;i<lists.length();i++){JSONObject p=lists.getJSONObject(i);JSONArray rows=p.getJSONArray("rows");int saved=0;for(int j=0;j<rows.length();j++)if(lib.has(rows.getJSONObject(j).optString("id")))saved++;b.append(p.optString("name")).append(": ").append(saved).append(" / ").append(rows.length()).append(" saved\n");}message=b.toString();}catch(Exception ignored){}new RelayDialog(this).setTitle("Import playlists").setMessage(message).setPositiveButton(raw.isEmpty()?"Choose file":"Match & save",(d,w)->{if(raw.isEmpty())pickPlaylist();else new RelayDialog(this).setTitle("Match & save").setMessage("Reuse saved songs and download exact openly licensed matches only. Existing songs stay saved.").setPositiveButton("Start / resume",(x,y)->runPlaylistImport()).setNegativeButton("Cancel",null).show();}).setNeutralButton("Choose file",(d,w)->{if(!busy)pickPlaylist();}).setNegativeButton(busy?"Pause":"Close",(d,w)->playlistPaused=true).show();}
    void pickPlaylist(){if(busy){note("Pause the import first");return;}startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),79);}
    void runPlaylistImport(){if(busy)return;playlistPaused=false;work(()->{JSONArray lists=new JSONArray(lib.prefs.getString("playlistImportQueue","[]"));for(int i=0;i<lists.length();i++){JSONObject p=lists.getJSONObject(i);String name=p.optString("name","Imported").replace(',',' ').trim();if(name.isEmpty())name="Imported";if(name.length()>80)name=name.substring(0,80);JSONArray rows=p.getJSONArray("rows");for(int j=0;j<rows.length();j++){if(playlistPaused||closed){note("Playlist import paused");return;}JSONObject row=rows.getJSONObject(j);if(row.optString("status").equals("saved")&&lib.has(row.optString("id")))continue;note("Import • "+(j+1)+" / "+rows.length()+" • "+row.optString("title"));ArrayList<JSONObject> matches=new ArrayList<>();for(JSONObject t:lib.saved())if(PlaylistImport.match(row,t))matches.add(t);JSONObject t=null;if(PlaylistImport.key(row.optString("artist")).isEmpty())row.put("status","ambiguous");else if(matches.size()==1)t=matches.get(0);else if(matches.size()>1)row.put("status","ambiguous");else{android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);if(cm==null||cm.isActiveNetworkMetered())throw new IOException("Connect to unmetered Wi-Fi to continue playlist downloads");JSONArray catalog=OpenMusic.search(row.optString("title")+" "+row.optString("artist"));for(int k=0;k<catalog.length();k++){JSONObject r=catalog.getJSONObject(k);JSONObject candidate=obj("title",r.optString("title"),"artist",r.optString("creator"),"duration",r.optDouble("duration",0)/1000);if(PlaylistImport.match(row,candidate))matches.add(r);}if(matches.size()==1&&!playlistPaused){JSONObject r=matches.get(0);String id="openverse-"+r.optString("id");if(!lib.has(id)){File part=lib.temp();try{OpenMusic.save(r,part,lib.budget()-lib.used());lib.commit(obj("id",id,"title",r.optString("title"),"artist",r.optString("creator"),"license",r.optString("license"),"license_url",r.optString("license_url"),"source",r.optString("foreign_landing_url")),part,false);}finally{part.delete();}}t=lib.get(id);}else row.put("status",matches.isEmpty()?"unavailable":"ambiguous");}if(t!=null){String id=t.optString("id");LinkedHashSet<String> groups=new LinkedHashSet<>(Arrays.asList(t.optString("playlists").split(",")));groups.remove("");groups.add(name);lib.patch(id,"playlists",String.join(",",groups));row.put("id",id).put("status","saved");}JSONArray order=new JSONArray();for(int k=0;k<rows.length();k++){String id=rows.getJSONObject(k).optString("id");if(!id.isEmpty())order.put(id);}if(!lib.prefs.edit().putString("playlistImportQueue",lists.toString()).putString("importOrder:"+name,order.toString()).commit())throw new IOException("Cannot checkpoint playlist import");}}note("Playlist import finished; unmatched songs were skipped");ui.post(()->openUnfilteredLibrary("saved"));});}
    void checkAppUpdates(){if(releaseUpdates!=null)releaseUpdates.check(true);}
    void updateFullPage(){if(!BuildConfig.FULL||fullHeader==null)return;boolean pip=isInPictureInPictureMode();refreshPlayerBackground();String page=visualPage?"playing":fullView;if(!visualPage){if(tab.equals("transfers"))page="downloads";else if(localTab())page="library";else if(tab.equals("shared"))page="devices";else page="discover";fullView=page;}if(!page.equals(shownPage)){compactHeader(false,false);shownPage=page;if(!visualPage&&!lib.prefs.getBoolean("reduceMotion",false)&&android.animation.ValueAnimator.areAnimatorsEnabled()){
        fullHeading.animate().cancel();fullHeading.setAlpha(.48f);fullHeading.setTranslationY(dp(6));fullHeading.animate().alpha(1f).translationY(0).setDuration(170).start();
    }}fullHeader.setVisibility(pip?View.GONE:View.VISIBLE);fullHeader.setOnClickListener(visualPage?v->toggleVisual():null);fullHeader.setContentDescription(visualPage?"Return to library":"Relay Music");((TextView)((LinearLayout)fullHeader.getChildAt(1)).getChildAt(0)).setText(visualPage?"‹  Now Playing":getResources().getConfiguration().screenWidthDp<360?"Relay":"Relay Music");boolean compact=getResources().getConfiguration().screenHeightDp<780;fullHeading.setVisibility(pip||visualPage||smallHeight()&&!page.equals("downloads")?View.GONE:View.VISIBLE);fullHeading.setTextSize(compact?25:31);boolean hello=!compact&&!visualPage&&page.equals("discover")&&!profileName().isEmpty();
    fullSubtitle.setVisibility(hello?View.VISIBLE:View.GONE);fullSubtitle.setMaxLines(1);fullSubtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);if(discovery!=null)discovery.setVisibility(lib.prefs.getBoolean("relatedMusic",true)&&!(compact&&tab.equals("search"))?View.VISIBLE:View.GONE);if(discoveryLabel!=null)discoveryLabel.setVisibility(lib.prefs.getBoolean("relatedMusic",true)&&!compact?View.VISIBLE:View.GONE);fullHeading.setText(page.equals("playing")?"Now playing":page.equals("downloads")?"Downloads":page.equals("library")?(tab.equals("saved")?"Saved music":"Your library"):page.equals("devices")?"Devices":"Discover");fullSubtitle.setText(hello?"For "+profileName():page.equals("playing")?"Live audio spectrum":page.equals("library")?"Music you can take anywhere.":page.equals("devices")?"Your music, on every device.":"Find your next mix.");if(unifiedBar!=null){
            unifiedBar.setVisibility(!pip&&(page.equals("discover")||page.equals("library"))?View.VISIBLE:View.GONE);
            String label=localTab()?tab.equals("recent")?"History":tab.equals("favorites")?"Stars":tab.equals("local")?"Local":tab.equals("saved")?"Saved":"Library":"Music";
            if(!scopeButton.getText().toString().equals(label+" ▾"))scopeButton.setText(label+" ▾");
            if(!tab.equals(lastScope520)){
                lastScope520=tab;search.setHint(localTab()?"Filter songs":"Songs, artists");
                String wanted=localTab()?librarySearch.getText().toString():tab.equals("search")?search.getText().toString():"";
                if(!wanted.equals(search.getText().toString()))search.setText(wanted);
            }
        }
        fullDiscover.setVisibility(!pip&&page.equals("discover")?View.VISIBLE:View.GONE);if(page.equals("library")&&libraryFilters!=null){
            String[] keys={"all","saved","local","favorites","recent"};
            for(int i=0;i<keys.length;i++){
                Button filter=(Button)libraryFilters.getChildAt(i);boolean on=tab.equals(keys[i]);
                filter.setPadding(dp(14),0,dp(14),0);
                filter.setTextColor(on?themedAccent:SLATE);
                filter.setBackground(fullShape(on?blend(INK,themedAccent,.16f):Color.TRANSPARENT,20));
                filter.setSelected(on);
            }
        }
        fullLibrary.setVisibility(!pip&&page.equals("library")?View.VISIBLE:View.GONE);fullDevices.setVisibility(!pip&&page.equals("devices")?View.VISIBLE:View.GONE);status.setVisibility(!pip&&!visualPage?View.VISIBLE:View.GONE);player.setVisibility(pip?View.GONE:View.VISIBLE);if(fullVolume.getParent()==player)fullVolume.setVisibility(page.equals("playing")&&fullStudioExpanded?View.VISIBLE:View.GONE);nowOptions.setVisibility(page.equals("playing")?View.VISIBLE:View.GONE);fullStudioToggle.setText("More  ⋯");lyricsControl.setText(readingLyrics?"Visuals":"Lyrics");if(view520!=null)view520.setVisibility(visualPage||page.equals("devices")?View.GONE:View.VISIBLE);if(fullArtist!=null)fullArtist.setVisibility(!pip&&visualPage?View.VISIBLE:View.GONE);fullIdentity.setVisibility(page.equals("playing")?View.GONE:View.VISIBLE);clockRow.setVisibility(visualPage?View.VISIBLE:View.GONE);seek.setVisibility(visualPage?View.VISIBLE:View.GONE);fullTransport.setVisibility(visualPage?View.VISIBLE:View.GONE);refreshTransport();if(largeNowTitle!=null)largeNowTitle.setVisibility(!pip&&visualPage?View.VISIBLE:View.GONE);if(nowOptions!=null)nowOptions.setBackground(glassSurface(16));int edge=visualPage?dp(Math.max(12,Math.max(getResources().getConfiguration().screenWidthDp/22,(getResources().getConfiguration().screenWidthDp-540)/2))):dp(8);
        player.setPadding(edge,dp(4),edge,dp(visualPage&&getResources().getConfiguration().screenHeightDp>650?12:4));player.setBackground(page.equals("playing")?fullShape(Color.TRANSPARENT,20):glassSurface(22));fullNav.setVisibility(pip||visualPage?View.GONE:View.VISIBLE);boolean shortPlayer=visualPage&&getResources().getConfiguration().screenHeightDp<620;if(playingBreathingRoom!=null){int space=pip||visualPage?0:2;ViewGroup.LayoutParams lp=playingBreathingRoom.getLayoutParams();if(lp.height!=dp(space)){lp.height=dp(space);playingBreathingRoom.setLayoutParams(lp);}playingBreathingRoom.setVisibility(space>0?View.VISIBLE:View.GONE);}if(largeNowTitle!=null)largeNowTitle.setTextSize(shortPlayer?21:27);if(fullArtist!=null&&shortPlayer)fullArtist.setVisibility(View.GONE);boolean showingTransfers=page.equals("downloads")&&!pip;
        list.setVisibility(pip||visualPage||showingTransfers?View.GONE:View.VISIBLE);
        transfers.setVisibility(showingTransfers?View.VISIBLE:View.GONE);
        if(showingTransfers)status.setVisibility(View.GONE);if(smallHeight()&&largeNowTitle!=null)largeNowTitle.setMaxLines(1);if(reader!=null)reader.setVisibility(!pip&&visualPage&&readingLyrics?View.VISIBLE:View.GONE);spectrum.setVisibility(pip||visualPage&&!readingLyrics?View.VISIBLE:View.GONE);for(Map.Entry<String,Button> e:fullTabs.entrySet()){boolean selected=page.equals(e.getKey());e.getValue().setBackground(fullShape(selected?blend(INK,themedAccent,.20f):Color.TRANSPARENT,12));e.getValue().setTextColor(selected?themedAccent:SLATE);e.getValue().setSelected(selected);}if(inlineLyric!=null){if(visualPage&&!pip)updateInlineLyrics();else hideInlineLyrics();}if(downloadQueueButton!=null)downloadQueueButton.setVisibility(!pip&&!visualPage&&!showingTransfers&&downloadsRunning>0&&!smallHeight()?View.VISIBLE:View.GONE);if(pip)transferMeter.setVisibility(View.GONE);}
    @Override public void onCreate(Bundle state){initAppearance();super.onCreate(state);lib=new Library(this);indexWorker.execute(()->{try{AudioVolumes.refresh(this);lib.checkpoint();lib.cleanStaleParts();}catch(Exception e){android.util.Log.e("Relay","Library index checkpoint failed",e);}});if(BuildConfig.FULL)searchIO.execute(()->{try{Standalone.warm(getApplicationContext());}catch(Exception ignored){}});updateSystemBars();root=col();int side=dp(Math.min(42,Math.max(12,getResources().getConfiguration().screenWidthDp/28))),top=dp(smallHeight()?6:12);
        root.setPadding(side,top,side,dp(8));root.setBackgroundColor(BG);if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,in)->{android.graphics.Insets b=in.getInsets(WindowInsets.Type.systemBars());v.setPadding(side+b.left,top+b.top,side+b.right,dp(8)+b.bottom);return in;});setContentView(root);
        if(BuildConfig.FULL){setupFull();}else{loadPortrait();
        TextView brand=heading("Relay Music",23);LinearLayout liteHeader=row();ImageView liteLogo=new ImageView(this);liteLogo.setImageResource(R.drawable.relay_icon);liteHeader.addView(liteLogo,new LinearLayout.LayoutParams(dp(34),dp(34)));brand.setPadding(dp(10),0,0,0);liteHeader.addView(brand,new LinearLayout.LayoutParams(0,-2,1));Button liteSettingsButton=fullButton("⚙",this::liteSettings,false);liteSettingsButton.setBackground(glassSurface(16));liteSettingsButton.setContentDescription("Settings");liteHeader.addView(liteSettingsButton,new LinearLayout.LayoutParams(dp(48),dp(48)));liteHeader.setBackground(glassSurface(20));brand.setTextSize(18);
        profileBadge=fullButton("",this::profilePage,false);profileBadge.setContentDescription("Your profile");
        liteHeader.addView(profileBadge,2,new LinearLayout.LayoutParams(dp(44),dp(44)));updateBadge();
        root.addView(liteHeader);storage=text("",13,MUTED);root.addView(storage);meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);meter.setMax(1000);meter.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));root.addView(meter,new LinearLayout.LayoutParams(-1,dp(8)));
        LinearLayout actions=row();weighted(actions,btn("Sync",this::syncAudio));weighted(actions,btn("Connect",this::wifiDialog));weighted(actions,btn("Nearby",this::receiveDialog));weighted(actions,btn("Storage",this::storageDialog));root.addView(actions);
        LinearLayout tabs=row();weighted(tabs,btn("Offline",()->{searchGeneration++;groupField=groupValue="";tab="saved";visualPage=false;updateVisual();render();}));weighted(tabs,btn("Groups",this::organize));weighted(tabs,btn("PC shares",this::browseShares));weighted(tabs,btn("Discover",()->{visualPage=false;updateVisual();if(BuildConfig.FULL)discover();else{tab="search";render();search.requestFocus();}}));root.addView(tabs);
        LinearLayout query=row();query.setBackground(glassSurface(16));search=new EditText(this);search.setBackgroundColor(Color.TRANSPARENT);search.setPadding(dp(12),dp(8),dp(4),dp(8));search.setTextColor(TEXT);search.setHintTextColor(MUTED);search.setSingleLine();search.setHint("Search music on your PC");weighted(query,search);query.addView(btn("Go",this::find));root.addView(query);if(BuildConfig.FULL){discoveryLabel=text("For you • search for music or tap a suggestion",12,MUTED);root.addView(discoveryLabel);discovery=row();root.addView(discovery);recommendations();}search.setOnEditorActionListener((v,a,event)->{find();return true;});status=text("Offline library • Receive USB, Bluetooth or Wi-Fi music.",13,MUTED);status.setPadding(0,dp(6),0,dp(8));root.addView(status);downloadQueueButton=btn("Downloads",this::showDownloads);downloadQueueButton.setVisibility(View.GONE);root.addView(downloadQueueButton);transferMeter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);transferMeter.setMax(1000);transferMeter.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));transferMeter.setVisibility(View.GONE);root.addView(transferMeter,new LinearLayout.LayoutParams(-1,dp(8)));
        list=trackViewport();list.setDivider(null);list.setCacheColorHint(Color.TRANSPARENT);adapter=new TrackAdapter();list.setAdapter(adapter);root.addView(list,new LinearLayout.LayoutParams(-1,0,1));addResultControls();if(BuildConfig.FULL){spectrum=new RelaySpectrum(this,lib);spectrum.useCovers(covers);spectrum.onLightChanged(()->{if(visualPage&&root.getBackground()!=null)root.getBackground().invalidateSelf();});spectrum.setVisibility(View.GONE);spectrum.setClipBounds(null);installSwipes();root.addView(spectrum,new LinearLayout.LayoutParams(-1,0,1));LinearLayout extra=row();weighted(extra,btn("Now playing",this::toggleVisual));weighted(extra,btn("Favorites",()->{visualPage=false;updateVisual();searchGeneration++;tab="favorites";render();}));weighted(extra,btn("Recent",()->{visualPage=false;updateVisual();searchGeneration++;tab="recent";render();}));weighted(extra,btn("Mini",this::miniPlayer));root.addView(extra);}root.addView(btn("Import audio files",this::importFile));
        player=col();player.setPadding(dp(12),dp(8),dp(12),dp(8));player.setBackground(glassSurface(20));now=text("Nothing playing",21,TEXT);player.addView(now);clock=text("0:00 / 0:00",12,MUTED);player.addView(clock);seek=new SeekBar(this);seek.setMax(1000);seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int v,boolean user){}public void onStartTrackingTouch(SeekBar s){dragging=true;}public void onStopTrackingTouch(SeekBar s){dragging=false;command("seek",TimelineMath.target(PlaybackService.duration,s.getProgress(),s.getMax()));}});player.addView(seek);LinearLayout controls=row();weighted(controls,btn("−30s",()->command("back",0)));play=btn("Play",()->command("toggle",0));weighted(controls,play);weighted(controls,btn("+30s",()->command("forward",0)));weighted(controls,btn("Stop",()->command("stop",0)));repeat=btn("Repeat",this::toggleRepeat);repeat.setTextSize(11);repeat.setPadding(0,0,0,0);weighted(controls,repeat);player.addView(controls);updateRepeat();if(BuildConfig.FULL){LinearLayout volume=row();TextView vl=text("Volume "+lib.prefs.getInt("volumePercent",100)+"%",12,MUTED);volume.addView(vl);SeekBar gain=new SeekBar(this);gain.setMax(200);gain.setProgress(lib.prefs.getInt("volumePercent",100));volume.addView(gain,new LinearLayout.LayoutParams(0,-2,1));gain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int p,boolean user){vl.setText("Volume "+p+"%");if(user){lib.prefs.edit().putInt("volumePercent",p).apply();command("volume",p);}}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});player.addView(volume);}root.addView(player);render();}
        Button updateBadge=BuildConfig.FULL?fullButton("↑",()->{},false):btn("↑",()->{});updateBadge.setContentDescription("Update available");updateBadge.setSingleLine(true);updateBadge.setPadding(0,0,0,0);updateBadge.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);if(BuildConfig.FULL){fullHeader.addView(updateBadge,fullHeader.getChildCount()-1,new LinearLayout.LayoutParams(dp(60),dp(44)));}else{LinearLayout header=(LinearLayout)root.getChildAt(0);header.addView(updateBadge,new LinearLayout.LayoutParams(dp(60),-2));}releaseUpdates=new ReleaseUpdates(this,updateBadge);groupControls();
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
        if(state==null)handleIncoming(getIntent());
    }
    private static void setChanged(TextView view,String text){
        if(!android.text.TextUtils.equals(view.getText(),text))view.setText(text);
    }
    private final Runnable tick=new Runnable(){public void run(){if(closed||!visible)return;syncBeat();if(SyncService.running||syncWasRunning||!SyncService.message.equals(lastSyncMessage)&&!SyncService.message.equals("Ready to sync")){if(!busy){String msg=SyncService.message;if(!msg.equals(lastSyncMessage)){status.setText(msg);lastSyncMessage=msg;}transferMeter.setVisibility(SyncService.running?View.VISIBLE:View.GONE);transferMeter.setIndeterminate(SyncService.percent<0);if(SyncService.percent>=0)transferMeter.setProgress(SyncService.percent*10);if(!SyncService.running||msg.startsWith("Sync complete"))render();}syncWasRunning=SyncService.running;}int pos=PlaybackService.displayPosition();if(BuildConfig.FULL&&!soundUiId.equals(PlaybackService.currentId)){soundUiId=PlaybackService.currentId;refreshSongSoundUi();}if(randomized!=null&&!randomized.equals(PlaybackService.queue520())){natural=randomized=null;orderStyle();}if(BuildConfig.FULL&&fullArt!=null&&(!fullArtId.equals(PlaybackService.currentId)||fullArtStamp!=CoverArt.savedStamp(lib,PlaybackService.currentId))){fullArtId=PlaybackService.currentId;fullArtStamp=CoverArt.savedStamp(lib,fullArtId);fullArt.setTag(null);covers.bind(fullArt,fullArtId);themeTrack(fullArtId);}if(BuildConfig.FULL&&PlaybackService.playing&&!PlaybackService.loading)maybePrefetchCaptions(PlaybackService.currentId);setChanged(now,PlaybackService.title.isEmpty()?"Nothing playing":PlaybackService.title+(PlaybackService.online?" • Online":""));if(largeNowTitle!=null)setChanged(largeNowTitle,PlaybackService.title.isEmpty()?"Nothing playing":PlaybackService.title);if(BuildConfig.FULL){setChanged(clock,PlaybackService.loading?"Connecting…":fmt(pos/1000.0));setChanged(endClock,PlaybackService.duration>0?fmt(PlaybackService.duration/1000.0):PlaybackService.online?"Live":"");}else setChanged(clock,PlaybackService.loading?"Connecting / buffering…":fmt(pos/1000.0)+(PlaybackService.duration>0?" / "+fmt(PlaybackService.duration/1000.0):PlaybackService.online?" • Live stream":" / 0:00"));seek.setEnabled(!PlaybackService.loading&&PlaybackService.seekable);refreshTransport();if(BuildConfig.FULL){if(fullArtist!=null&&!fullArtistId.equals(PlaybackService.currentId)){fullArtistId=PlaybackService.currentId;fullArtist.setText(lib.get(fullArtistId).optString("artist",""));}}if(!dragging)seek.setProgress(TimelineMath.progress(PlaybackService.duration,pos,seek.getMax()));if(!PlaybackService.error.isEmpty()){status.setText(PlaybackService.error);PlaybackService.error="";}ui.postDelayed(this,PlaybackService.playing?1000:2000);}};
    static String fmt(double sec){
        long s=Math.max(0,(long)sec),minutes=s/60%60,seconds=s%60;
        return (s>=3600?s/3600+":"+(minutes<10?"0":""):"")+minutes+":"+(seconds<10?"0":"")+seconds;
    } static String mb(long n){return String.format(Locale.ROOT,"%.1f MB",n/1e6);}
    private final ExecutorService indexWorker=Executors.newSingleThreadExecutor();
    private BrowseIndex browse=new BrowseIndex(-1);
    private boolean indexing=false;
    private final Runnable filterLibrary=this::render;
    private boolean indexed(String id){return browse.lengths.containsKey(id)||(BuildConfig.FULL&&DeviceMusic.isDevice(id)&&DeviceMusic.uri(id)!=null);}
    void render(){
        if(closed||!visible)return;
        if(browse.generation!=Library.revision.get()&&!indexing){
            indexing=true;
            indexWorker.execute(()->{
                try{
                    BrowseIndex next=lib.browse();
                    ui.post(()->{
                        indexing=false;
                        if(closed)return;
                        browse=next;
                        if(!visible)return;
                        if(BuildConfig.FULL&&!initialDiscover){
                            initialDiscover=true;
                            if(!tab.equals("discover")||visualPage||searchGeneration!=0){render();return;}
                            preloadMix();
                            if(!browse.saved.isEmpty()){openUnfilteredLibrary("saved");return;}
                            if(CoverArt.connected(this)){
                                remote=readyMix;showFullDiscover();return;
                            }
                            tab="all";fullView="library";
                        }
                        render();
                    });
                }catch(Exception e){ui.post(()->{indexing=false;if(!closed)error(e);});}
            });
        }
        ArrayList<JSONObject> saved=browse.saved;
        long used=browse.bytes,max=lib.budget(),duration=browse.seconds;
        int unknown=browse.unknown;
        storage.setText(mb(used)+" / "+mb(max)+"  •  "+saved.size()+" tracks"+(BuildConfig.FULL?"  •  "+(duration/60)+" min"+(unknown>0?" ("+unknown+" unknown)":""):""));meter.setProgress((int)Math.min(1000,1000*used/max));ArrayList<JSONObject> tracks=new ArrayList<>();if(localTab()){if(tab.equals("all")||tab.equals("saved"))tracks.addAll(saved);
            if(tab.equals("all")||tab.equals("local"))tracks.addAll(browse.local);
            if(tab.equals("favorites")||tab.equals("recent"))tracks.addAll(browse.history);
            if(tab.equals("favorites"))tracks.removeIf(t->!t.optBoolean("favorite"));if(tab.equals("saved")||tab.equals("all")||tab.equals("local")){if(!groupField.isEmpty()&&!groupValue.isEmpty())tracks.removeIf(t->!matchesGroup(t));tracks.sort((a,b)->a.optString(sortField).compareToIgnoreCase(b.optString(sortField)));if(groupField.equals("playlists")){try{JSONArray order=new JSONArray(lib.prefs.getString("importOrder:"+groupValue,"[]"));HashMap<String,Integer> rank=new HashMap<>();for(int n=0;n<order.length();n++)rank.putIfAbsent(order.optString(n),n);tracks.sort(Comparator.comparingInt(t->rank.getOrDefault(t.optString("id"),Integer.MAX_VALUE)));}catch(Exception ignored){}}}if(tab.equals("recent")){tracks.removeIf(t->t.optLong("played")==0);tracks.sort((x,y)->Long.compare(y.optLong("played"),x.optLong("played")));}}else {boolean paged=tab.equals("search")||tab.equals("discover");int start=paged?resultPage*20:0,end=paged?Math.min(remote.length(),start+20):remote.length();for(int i=start;i<end;i++){JSONObject r=remote.optJSONObject(i);if(r!=null&&(!tab.equals("discover")||safeMusic520(r)))tracks.add(r);}}if(resultControls!=null){boolean show=!visualPage&&(tab.equals("search")||tab.equals("discover"))&&remote.length()>0;resultControls.setVisibility(show?View.VISIBLE:View.GONE);int pages=Math.max(1,(remote.length()+19)/20);resultPageText.setText((resultPage+1)+" / "+pages);prevResults.setEnabled(resultPage>0);nextResults.setEnabled(resultPage+1<pages);moreResults.setVisibility(tab.equals("search")&&(canLoadMoreResults||loadingMoreResults)?View.VISIBLE:View.GONE);moreResults.setEnabled(!loadingMoreResults);moreResults.setText(loadingMoreResults?"Loading…":"Load more");}if(BuildConfig.FULL&&localTab()&&librarySearch!=null){String q=librarySearch.getText().toString().toLowerCase(Locale.ROOT).trim();if(!q.isEmpty()){String[] terms=q.split("\\s+");tracks.removeIf(t->!browse.matches(t.optString("id"),terms));}}adapter.rows=tracks;refreshSavedSelection();adapter.notifyDataSetChanged();if(!visualPage){list.setVisibility(View.VISIBLE);list.requestLayout();}if(BuildConfig.FULL)updateFullPage();}
    // Only visible list rows allocate views; reuse them as the user scrolls.
    class TrackAdapter extends BaseAdapter {
        int columns(){return !BuildConfig.FULL||rows.isEmpty()||selectingSaved||tab.equals("shared")||!lib.prefs.getBoolean("tile520",false)?1:Math.max(2,Math.min(5,getResources().getConfiguration().screenWidthDp/154));}
        public int getViewTypeCount(){return 2;}
        public int getItemViewType(int i){return columns()>1?1:0;}

        ArrayList<JSONObject> rows=new ArrayList<>();
        public int getCount(){return Math.max(1,(rows.size()+columns()-1)/columns());}public Object getItem(int p){return rows.isEmpty()?null:rows.get(p*columns());}public long getItemId(int p){return p;}
        class Holder { int glassAccent;boolean active;CheckBox selected;TextView title,info;LinearLayout actions;Button primary,fav,remove,online,groups,compactPlay,compactMore;LinearLayout compactActions;ImageView art; }
        public View getView(int p,View convert,android.view.ViewGroup parent){if(columns()>1)return tileStrip(p,columns(),convert);return rowView(p,convert,parent);}
        View rowView(int p,View convert,ViewGroup parent){Holder h;if(convert==null){LinearLayout card=col();card.setPadding(dp(9),dp(6),dp(4),dp(6));h=new Holder();h.selected=new CheckBox(MainActivity.this);h.selected.setText("Select song");h.selected.setTextColor(TEXT);h.selected.setButtonTintList(android.content.res.ColorStateList.valueOf(BuildConfig.FULL?themedAccent:ACCENT));h.selected.setVisibility(View.GONE);h.title=text("",16,TEXT);h.title.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));h.info=text("",12,MUTED);if(BuildConfig.FULL){card.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x223eaf98),fullShape(Color.TRANSPARENT,10),fullShape(Color.WHITE,10)));LinearLayout top=row();top.addView(h.selected,new LinearLayout.LayoutParams(-2,-2));h.selected.setText("");h.art=new ImageView(MainActivity.this);h.art.setScaleType(ImageView.ScaleType.CENTER_CROP);h.art.setBackground(fullShape(palette(0xff30443e,0xffdbe9e3),9));h.art.setClipToOutline(true);top.addView(h.art,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout meta=col();meta.setPadding(dp(10),0,0,0);h.title.setMaxLines(2);h.title.setEllipsize(android.text.TextUtils.TruncateAt.END);h.info.setMaxLines(2);h.info.setEllipsize(android.text.TextUtils.TruncateAt.END);h.info.setPadding(0,dp(3),0,0);meta.addView(h.title);meta.addView(h.info);top.addView(meta,new LinearLayout.LayoutParams(0,-2,1));h.compactActions=row();h.compactPlay=fullButton("▶",()->{},false);h.compactMore=fullButton("⋯",()->{},false);h.compactActions.addView(h.compactPlay,new LinearLayout.LayoutParams(dp(BuildConfig.FULL?48:40),-2));h.compactActions.addView(h.compactMore,new LinearLayout.LayoutParams(dp(BuildConfig.FULL?48:40),-2));top.addView(h.compactActions);card.addView(top);}else{LinearLayout top=row();top.addView(h.selected,new LinearLayout.LayoutParams(-2,-2));h.selected.setText("");LinearLayout meta=col();h.title.setMaxLines(2);h.title.setEllipsize(android.text.TextUtils.TruncateAt.END);meta.addView(h.title);meta.addView(h.info);top.addView(meta,new LinearLayout.LayoutParams(0,-2,1));h.compactActions=row();h.compactPlay=btn("▶",()->{});h.compactMore=btn("⋯",()->{});h.compactActions.addView(h.compactPlay,new LinearLayout.LayoutParams(dp(BuildConfig.FULL?48:40),-2));h.compactActions.addView(h.compactMore,new LinearLayout.LayoutParams(dp(BuildConfig.FULL?48:40),-2));top.addView(h.compactActions);card.addView(top);}h.actions=row();h.primary=BuildConfig.FULL?fullButton("Play",()->{},true):btn("Play",()->{});h.online=BuildConfig.FULL?fullButton("Online",()->{},false):btn("Play online",()->{});h.fav=BuildConfig.FULL?fullButton("♡",()->{},false):btn("♡",()->{});h.remove=BuildConfig.FULL?fullButton("Remove",()->{},false):btn("Remove",()->{});weighted(h.actions,h.primary);weighted(h.actions,h.online);if(BuildConfig.FULL){h.fav.setMinWidth(0);h.actions.addView(h.fav,new LinearLayout.LayoutParams(dp(44),-2));}else weighted(h.actions,h.fav);if(BuildConfig.FULL){h.groups=fullButton("Add to…",()->{},false);weighted(h.actions,h.groups);}weighted(h.actions,h.remove);card.addView(h.actions);card.setTag(h);convert=card;}else h=(Holder)convert.getTag();
            if(rows.isEmpty()){h.glassAccent=0;h.title.setTextColor(TEXT);convert.setBackground(fullShape(Color.TRANSPARENT,16));h.selected.setOnCheckedChangeListener(null);h.selected.setVisibility(View.GONE);h.compactActions.setVisibility(View.GONE);convert.setOnClickListener(null);convert.setOnLongClickListener(null);if(h.art!=null){covers.bindRow(h.art,"");h.art.setVisibility(View.GONE);}h.title.setText(tab.equals("saved")?"No saved music yet":tab.equals("shared")?"No shared audio":tab.equals("favorites")?"No favorites yet":tab.equals("recent")?"No listening history yet":"Enter a search above");h.info.setText(tab.equals("saved")?BuildConfig.FULL?"Save music from Discover or import your files.":"Import audio or sync from your PC.":tab.equals("shared")?"Share a saved track on your computer.":"");h.actions.setVisibility(View.GONE);return convert;}
            JSONObject r=rows.get(p);String id=r.optString("id");final String video=videoId(r);final String tid=video.isEmpty()?id:"yt-"+video;final boolean shared=tab.equals("shared");if(h.art!=null){h.art.setVisibility(View.VISIBLE);covers.bindRow(h.art,tid);}boolean currentTrack=tid.equals(PlaybackService.currentId);
            int lineColor=currentTrack?themedAccent:TEXT;
            h.title.setTextColor(lineColor);
            h.compactPlay.setTextColor(currentTrack?themedAccent:TEXT);
            h.compactMore.setTextColor(SLATE);
            if(h.glassAccent!=themedAccent||h.active!=currentTrack){
                h.glassAccent=themedAccent;h.active=currentTrack;
                convert.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33000000|(themedAccent&0xffffff)),
                    glass(18,true,currentTrack),fullShape(Color.WHITE,18)));
            }
            h.title.setText(r.optString("title","Untitled"));String info=r.optString("artist","Unknown artist")+"  •  "+(r.optDouble("duration",0)>0?fmt(r.optDouble("duration",0)):"Length unknown");if(BuildConfig.FULL&&tab.equals("discover")){String date=r.optString("published");if(date.length()==10)try{long age=java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.parse(date),java.time.LocalDate.now());info+=" • "+(age>=0&&age<=7?"New · ":"")+date;}catch(Exception ignored){}if(!r.optString("recommendReason").isEmpty())info+=" • "+r.optString("recommendReason");}if(r.optLong("size")>0)info+="  •  "+mb(r.optLong("size"));if(r.optDouble("kbps",0)>0)info+="  •  "+r.optString("codec").toUpperCase(Locale.ROOT)+" "+Math.round(r.optDouble("kbps"))+" kbps";if(BuildConfig.FULL){for(String key:new String[]{"album","date","folder"})if(!r.optString(key).isEmpty())info+=" • "+r.optString(key);convert.setOnLongClickListener(v->{if(savedEligible(tid)&&savedSelectionPage()){selectingSaved=true;selectedSaved.add(tid);render();return true;}if(lib.has(tid)){trackActions(tid);return true;}if(tab.equals("search")||tab.equals("discover")){selectMultipleResults();return true;}return false;});}h.info.setText(info);boolean exists=indexed(tid);boolean choosing=selectingSaved&&savedSelectionPage();boolean compactSaved=!choosing&&(BuildConfig.FULL||exists&&localTab());if(!compactSaved&&!choosing){if(BuildConfig.FULL)h.primary.setBackground(fullShape(themedAccent,13));DownloadItem downloading=downloadItems.get(tid);boolean queued=downloading!=null&&!downloading.finished;h.primary.setText(queued?(downloading.running?"Saving…":"Queued"):exists?"Play":BuildConfig.FULL?"Save":"Save offline");h.primary.setOnClickListener(v->{if(queued){showDownloads();return;}if(exists)start(tid);else if(shared)saveShare(r);else saveSearch(r);});h.online.setVisibility(!exists&&(shared||!video.isEmpty())?View.VISIBLE:View.GONE);h.online.setOnClickListener(v->playOnline(r,shared));h.fav.setVisibility(exists||BuildConfig.FULL&&!video.isEmpty()?View.VISIBLE:View.GONE);h.remove.setVisibility(exists&&!DeviceMusic.isDevice(tid)?View.VISIBLE:View.GONE);if(h.groups!=null){boolean videoAction=!exists&&!shared&&!video.isEmpty();h.groups.setVisibility(exists||videoAction?View.VISIBLE:View.GONE);h.groups.setText(videoAction?"Video":"Add to…");h.groups.setOnClickListener(v->{if(videoAction)openYouTube(r);else trackActions(tid);});}if(BuildConfig.FULL){h.remove.setText("Remove");h.remove.setContentDescription("Remove saved audio");boolean quick=!shared&&lib.prefs.getBoolean("quickVideo",false);h.online.setText(shared?"Online":quick?"Auto":"Play audio");if(quick)h.online.setOnClickListener(v->openYouTube(r));if(h.groups!=null&&!exists&&!shared&&!video.isEmpty()){h.groups.setText(quick?"Play audio":"Auto");h.groups.setOnClickListener(v->{if(quick)playOnline(r,false);else openYouTube(r);});}}if(exists||BuildConfig.FULL&&!video.isEmpty()){h.fav.setText(lib.get(tid).optBoolean("favorite")?"♥":"♡");h.fav.setOnClickListener(v->{if(!video.isEmpty())lib.rememberRemote(r,video,false);lib.patch(tid,"favorite",!lib.get(tid).optBoolean("favorite"));render();});}if(exists)h.remove.setOnClickListener(v->confirmRemoval(Collections.singletonList(tid)));}h.selected.setOnCheckedChangeListener(null);h.selected.setVisibility(choosing?View.VISIBLE:View.GONE);h.selected.setEnabled(choosing&&savedEligible(tid));h.selected.setChecked(selectedSaved.contains(tid));h.selected.setContentDescription("Select "+r.optString("title","song"));h.selected.setOnCheckedChangeListener((v,on)->{if(!selectingSaved||!savedEligible(tid))return;if(on)selectedSaved.add(tid);else selectedSaved.remove(tid);refreshSavedSelection();});h.compactActions.setVisibility(compactSaved?View.VISIBLE:View.GONE);h.compactPlay.setContentDescription("Play "+r.optString("title","song"));h.compactPlay.setText(tid.equals(PlaybackService.currentId)&&PlaybackService.playing?"Ⅱ":"▶");h.compactPlay.setOnClickListener(v->{if(tid.equals(PlaybackService.currentId))command("toggle",0);else if(exists)start(tid);else if(shared)playOnline(r,true);else if(BuildConfig.FULL&&lib.prefs.getBoolean("quickVideo",false))openYouTube(r);else playOnline(r,false);});h.compactMore.setTag("gridOptions");h.compactMore.setContentDescription("More actions for "+r.optString("title","song"));h.compactMore.setOnClickListener(v->{if(exists){savedTrackMore(tid);return;}ArrayList<String> labels=new ArrayList<>();ArrayList<Runnable> actions=new ArrayList<>();labels.add("Download");actions.add(()->{if(shared)saveShare(r);else saveSearch(r);});labels.add("Play audio");actions.add(()->playOnline(r,shared));if(!shared&&!video.isEmpty()){
                if(BuildConfig.FULL){
                    labels.add("Play next");actions.add(()->queueStream(r,true));
                    labels.add("Add to queue");actions.add(()->queueStream(r,false));
                }
                labels.add("Watch video");actions.add(()->openYouTube(r));labels.add(lib.get(tid).optBoolean("favorite")?"Remove favorite":"Favorite");actions.add(()->{lib.rememberRemote(r,video,false);lib.patch(tid,"favorite",!lib.get(tid).optBoolean("favorite"));render();});}new RelayDialog(MainActivity.this).setTitle(r.optString("title","Track")).setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run()).setNegativeButton("Close",null).show();});h.actions.setVisibility(choosing||compactSaved?View.GONE:View.VISIBLE);if(choosing){final CheckBox checkbox=h.selected;convert.setOnClickListener(v->{if(checkbox.isEnabled())checkbox.setChecked(!checkbox.isChecked());});convert.setOnLongClickListener(null);}else convert.setOnClickListener(BuildConfig.FULL?v->h.compactPlay.performClick():null);return convert;}
    }
    private static final java.util.regex.Pattern videoKey=java.util.regex.Pattern.compile("[A-Za-z0-9_-]{11}");
    static String videoId(JSONObject r){if(DeviceMusic.isDevice(r.optString("id"))||r.optString("id").startsWith("local-"))return "";String v=r.optString("youtubeId",r.optString("id"));if(v.startsWith("yt-"))v=v.substring(3);return videoKey.matcher(v).matches()?v:"";}
    void openYouTube(JSONObject r){String id=videoId(r);if(id.isEmpty()){note("Invalid video ID");return;}if(!CoverArt.connected(this)){note("Internet required to play video");return;}try{onlineGeneration++;if(!PlaybackService.currentId.isEmpty())command("stop",0);if(BuildConfig.FULL&&!lib.prefs.getBoolean("externalYouTube",false))startActivity(new Intent(this,EmbeddedVideoActivity.class).putExtra("videoId",id).putExtra("videoTitle",r.optString("title","YouTube video")));else startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/watch?v="+id)));}catch(Exception e){error(e);}}
    void playOnline(JSONObject r,boolean shared){
        if(shared){startOnline(r,true);return;}if(BuildConfig.FULL&&lib.prefs.getBoolean("onlineConsent",false)){startOnline(r,false);return;}
        new RelayDialog(this).setTitle("Listen online")
            .setMessage(BuildConfig.FULL?"Stream directly on this phone without saving a file. Continue only if you are authorized to retrieve this audio.":"Stream audio through your paired PC without saving a file. Confirm you are authorized to retrieve this audio. The PC and network must stay connected. Live streams may not support seeking.")
            .setNegativeButton("Cancel",null).setNeutralButton(BuildConfig.FULL?"Video": "Open YouTube",(d,w)->openYouTube(r))
            .setPositiveButton("Stream",(d,w)->{if(BuildConfig.FULL)lib.prefs.edit().putBoolean("onlineConsent",true).apply();startOnline(r,false);}).show();
    }
    void startOnline(JSONObject r,boolean shared){if(BuildConfig.FULL&&!shared){startStandalone(r);return;}final int generation=++onlineGeneration;note("Connecting to your PC…");playbackIO.execute(()->{try{if(closed||generation!=onlineGeneration)return;
        String host=RelayRoute.resolve(lib.prefs,false),cookie=lib.prefs.getString("cookie","");if(cookie.isEmpty())throw new IOException("Pair with your PC first");
        String id=shared?r.optString("id"):videoId(r),key=r.optString("key");
        if(shared){if(!key.matches("[A-Za-z0-9_-]{1,128}"))throw new IOException("Invalid share key");}else if(!id.matches("[A-Za-z0-9_-]{11}"))throw new IOException("Invalid video ID");
        String url=host+(shared?"/api/audio-share?key="+key:"/api/stream?id="+id);
        Intent i=new Intent(this,PlaybackService.class).setAction("stream").putExtra("id",shared?id:"yt-"+id).putExtra("title",r.optString("title","Online audio")).putExtra("artist",r.optString("artist")).putExtra("url",url).putExtra("cookie",cookie).putExtra("pin",lib.prefs.getString("pin","")).putExtra("shared",shared).putExtra("durationMs",TimelineMath.millis(r.optDouble("duration",0)));
        ui.post(()->{if(!closed&&generation==onlineGeneration){if(!shared)lib.rememberRemote(r,id,true);startForegroundService(i);note("Connecting to online audio • no offline file saved");}});
    }catch(Exception e){error(e);}});}
    long nextWarm;
    void warmFirst(JSONArray hits){
        if(!BuildConfig.FULL||!lib.prefs.getBoolean("quickStart",true)||hits.length()==0||!lib.prefs.getBoolean("onlineConsent",false)||lib.prefs.getBoolean("quickVideo",false)||Standalone.transferBusy()||SystemClock.elapsedRealtime()<nextWarm)return;
        android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        if(cm==null||cm.isActiveNetworkMetered())return;
        JSONObject first=hits.optJSONObject(0);if(first==null)return;
        final String id=videoId(first);if(id.isEmpty()||indexed("yt-"+id))return;
        int gen=searchGeneration,play=onlineGeneration;nextWarm=SystemClock.elapsedRealtime()+18000;
        ui.postDelayed(()->{if(!closed&&visible&&lib.prefs.getBoolean("quickStart",true)&&gen==searchGeneration&&play==onlineGeneration&&!cm.isActiveNetworkMetered()&&!Standalone.transferBusy()){
            searchIO.execute(()->{try{if(!closed&&gen==searchGeneration&&play==onlineGeneration)Standalone.resolve(getApplicationContext(),id);}catch(Exception ignored){}});
        }},320);
    }
    void startStandalone(JSONObject r){startStandalone(r,null);}
    void startStandalone(JSONObject r,ArrayList<String> upcoming){if(!CoverArt.connected(this)){note("Internet required to stream this track");return;}final int generation=++onlineGeneration;note("Resolving audio on this phone…");playbackIO.execute(()->{try{if(closed||generation!=onlineGeneration)return;String id=videoId(r);JSONObject media=Standalone.resolve(this,id);Intent i=new Intent(this,PlaybackService.class).setAction("stream").putExtra("id","yt-"+id).putExtra("title",r.optString("title","Online audio")).putExtra("artist",r.optString("artist")).putExtra("url",media.getString("url")).putExtra("headers",media.getJSONObject("headers").toString()).putExtra("direct",true).putExtra("durationMs",TimelineMath.millis(media.optDouble("duration",r.optDouble("duration",0))));ui.post(()->{if(!closed&&generation==onlineGeneration){lib.rememberRemote(r,id,true);if(upcoming!=null)i.putStringArrayListExtra("queue",upcoming);startForegroundService(i);note("Streaming directly • no PC or offline file");}});}catch(Exception e){if(generation==onlineGeneration)error(e);}});}
    private volatile int onlineGeneration=0;
    void toggleRepeat(){boolean on=!lib.prefs.getBoolean("repeatOne",false);lib.prefs.edit().putBoolean("repeatOne",on).apply();command("repeat",on?1:0);updateRepeat();}
    void updateRepeat(){
        boolean on=lib.prefs.getBoolean("repeatOne",false);
        String label=on?"Repeat one on":"Repeat one off";
        if(BuildConfig.FULL){
            if(repeatButton==null)return;
            transportIcon(repeatButton,on?R.drawable.relay_repeat_one:R.drawable.relay_repeat,on?themedAccent:TEXT);
            repeatButton.setContentDescription(label);repeatButton.setSelected(on);
        }else if(repeat!=null){
            repeat.setText(on?"↻1 ON":"↻1 OFF");repeat.setTextColor(on?ACCENT:TEXT);repeat.setContentDescription(label);
        }
    }
    void start(String id){onlineGeneration++;Intent i=new Intent(this,PlaybackService.class).setAction("play").putExtra("id",id);if(BuildConfig.FULL){ArrayList<String> q=new ArrayList<>();for(JSONObject t:adapter.rows)if(indexed(t.optString("id")))q.add(t.optString("id"));i.putStringArrayListExtra("queue",q);}startForegroundService(i);}
    void command(String a,int p){if(readingLyrics&&"seek".equals(a)){followVerse=true;snapVerse=true;liveVerse.setText("● Live");}if("stop".equals(a))onlineGeneration++;if(PlaybackService.currentId.isEmpty())return;startService(new Intent(this,PlaybackService.class).setAction(a).putExtra("position",p));}
    void storageDialog(){
        String key=lib.prefs.getString(AudioVolumes.SETTING,"");
        List<AudioVolumes.Choice> options=AudioVolumes.refresh(this);
        String here="Card unavailable";
        ArrayList<String> labels=new ArrayList<>();
        for(AudioVolumes.Choice choice:options){
            boolean active=key.equals(choice.key);
            if(active)here=choice.label;
            labels.add((active?"✓  ":"")+choice.label);
        }
        new RelayDialog(this).setTitle("Offline storage").setItems(new String[]{
            "Save new songs to  ·  "+here,"Storage limit  ·  "+mb(lib.budget())},(d,i)->{
            if(i==1){storageLimit();return;}
            new RelayDialog(this).setTitle("Save new songs to").setItems(labels.toArray(new String[0]),(x,j)->{
                AudioVolumes.Choice choice=options.get(j);
                new RelayDialog(this).setTitle(choice.label).setMessage("New downloads, imports and syncs use Relay’s app folder. Existing songs stay where they are. Removing Relay deletes app storage. Back up your music before uninstalling.").setNegativeButton("Cancel",null).setPositiveButton("Use this storage",(dialog,w)->work(()->{
                    File dir=AudioVolumes.require(this,choice.key);
                    if(dir.getUsableSpace()<64*Library.MB)throw new IOException("Storage is full");
                    if(!lib.prefs.edit().putString(AudioVolumes.SETTING,choice.key).commit())throw new IOException("Cannot save location");
                    Library.invalidateStorage();
                    note("New songs will save to "+choice.label);
                })).show();
            }).setNegativeButton("Cancel",null).show();
            if(options.size()==1)note("Insert a writable SD card to see more locations.");
        }).setNegativeButton("Close",null).show();
    }
    void storageLimit(){String[] names={"100 MB","250 MB","500 MB","1 GB","2 GB","5 GB","10 GB","50 GB","100 GB"};int[] vals={100,250,500,1000,2000,5000,10000,50000,100000};new RelayDialog(this).setTitle("Offline storage limit").setItems(names,(d,i)->{new RelayDialog(this).setMessage("Existing music is kept. New saves are blocked if they exceed the limit.").setNegativeButton("Cancel",null).setPositiveButton("Apply",(x,y)->work(()->{lib.setBudget(vals[i]);note("Storage limit updated");})).show();}).show();}
    // Download queue: owned by the UI thread. Workers only publish immutable progress messages.
    private static final ExecutorService DOWNLOAD_IO=Executors.newFixedThreadPool(BuildConfig.FULL?3:2);
    private final LinkedHashMap<String,DownloadItem> downloadItems=new LinkedHashMap<>();
    private final ArrayDeque<DownloadItem> waitingDownloads=new ArrayDeque<>();
    private final ThreadLocal<DownloadItem> downloadContext=new ThreadLocal<>();
    private int downloadsRunning=0;
    private TextView downloadDialogText;
    private Button downloadQueueButton;
    private static final class DownloadItem {
        final String id,title; final Task task; volatile boolean finished=false; boolean running=false;
        String detail="Queued";long started;
        DownloadItem(String id,String title,Task task){this.id=id;this.title=title;this.task=task;}
    }
    void enqueueDownload(String id,String title,Task task){
        if(closed)return;
        DownloadItem old=downloadItems.get(id);
        if(old!=null&&(!old.finished||old.running)){showDownloads();return;}
        if((busy&&downloadsRunning==0&&waitingDownloads.isEmpty())||SyncService.running){note("Finish or pause the current operation first");return;}
        if(waitingDownloads.size()+downloadsRunning>=128){note("Download queue full");return;}
        downloadItems.remove(id);DownloadItem item=new DownloadItem(id,title,task);downloadItems.put(id,item);waitingDownloads.add(item);
        busy=true;pumpDownloads();drawDownloads();render();
    }
    void pumpDownloads(){
        while(!closed&&downloadsRunning<(BuildConfig.FULL?3:2)&&!waitingDownloads.isEmpty()){
            DownloadItem item=waitingDownloads.remove();item.running=true;item.started=SystemClock.elapsedRealtime();item.detail="Preparing";downloadsRunning++;
            DOWNLOAD_IO.execute(()->{String result="Saved";downloadContext.set(item);
                try{item.task.run();}catch(Exception e){result=e.getMessage()==null?"Download failed":e.getMessage();String low=result.toLowerCase(Locale.ROOT);if(low.contains("not a bot")||low.contains("sign in")||low.contains("captcha"))result="YouTube requires verification";result="Failed: "+result;}finally{downloadContext.remove();}
                item.finished=true;final String message=result;
                ui.post(()->{if(closed)return;item.running=false;item.detail=message;
                    if("Saved".equals(message)){
                        JSONObject meta=lib.get(item.id);long bytes=meta.optLong("size");
                        if(bytes<=0)bytes=browse.lengths.getOrDefault(item.id,0L);
                        double seconds=Math.max(.1,(SystemClock.elapsedRealtime()-item.started)/1000.);
                        item.detail="Saved"+(bytes>0?"   ·   "+mb(bytes)+"   ·   "+String.format(Locale.ROOT,"%.2f MB/s average",bytes/1000000./seconds):"")
                            +"\n"+meta.optString("codec","").toUpperCase(Locale.ROOT)+(meta.optDouble("kbps",0)>0?"  "+Math.round(meta.optDouble("kbps"))+" kbps":"")
                            +(meta.optDouble("duration",0)>0?"   ·   "+fmt(meta.optDouble("duration")):"");
                    }downloadsRunning--;pumpDownloads();busy=downloadsRunning>0||!waitingDownloads.isEmpty();if(!busy)transferMeter.setVisibility(View.GONE);trimDownloads();drawDownloads();if(!BuildConfig.FULL&&"Saved".equals(message))ui.postDelayed(()->{if(closed)return;if(downloadItems.get(item.id)==item&&item.finished&&!item.running){downloadItems.remove(item.id);drawDownloads();if(visible)render();}},3000);if(visible)render();});
            });
        }
    }
    void trimDownloads(){Iterator<DownloadItem> it=downloadItems.values().iterator();while(downloadItems.size()>16&&it.hasNext()){DownloadItem x=it.next();if(x.finished&&!x.running)it.remove();}}
    void downloadProgress(DownloadItem item,String message){if(item==null||item.finished||closed)return;ui.post(()->{if(closed||item.finished)return;item.detail=message;if(BuildConfig.FULL&&tab.equals("transfers")){if(!refreshPending){refreshPending=true;ui.postDelayed(()->{refreshPending=false;if(!closed)drawDownloads();},160);}}else drawDownloads();});}
    void drawDownloads(){if(closed)return;refreshTransfers();int waiting=waitingDownloads.size();if(downloadQueueButton!=null){downloadQueueButton.setText("Downloads"+(downloadsRunning+waiting>0?" · "+(downloadsRunning+waiting):""));downloadQueueButton.setVisibility(BuildConfig.FULL&&(tab.equals("transfers")||visualPage||smallHeight()||waiting+downloadsRunning==0)||downloadItems.isEmpty()?View.GONE:View.VISIBLE);}if(downloadsRunning+waiting>0&&status!=null)status.setText(downloadsRunning+" downloading"+(waiting>0?" • "+waiting+" queued":""));if(downloadDialogText!=null){StringBuilder b=new StringBuilder();for(DownloadItem item:downloadItems.values())b.append(item.title).append("\n").append(item.detail).append("\n\n");downloadDialogText.setText(b.length()==0?"No downloads":b.toString().trim());}}
    void showDownloads(){if(closed)return;ScrollView scroll=new ScrollView(this);TextView content=text("",14,TEXT);content.setPadding(dp(20),dp(12),dp(20),dp(12));scroll.addView(content);downloadDialogText=content;AlertDialog dialog=new RelayDialog(this).setTitle("Downloads").setView(scroll).setPositiveButton("Close",null).setNegativeButton("Retry failed",(d,w)->{ArrayList<DownloadItem> failed=new ArrayList<>();for(DownloadItem item:downloadItems.values())if(item.finished&&item.detail.startsWith("Failed:"))failed.add(item);for(DownloadItem item:failed)enqueueDownload(item.id,item.title,item.task);}).setNeutralButton("Cancel queued",(d,w)->{for(DownloadItem item:waitingDownloads){item.finished=true;item.detail="Cancelled";}waitingDownloads.clear();busy=downloadsRunning>0;drawDownloads();render();}).create();dialog.setOnDismissListener(d->{if(downloadDialogText==content)downloadDialogText=null;});drawDownloads();dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText("Close");}
    interface Task{void run()throws Exception;}void work(Task t){work(t,true);}void work(Task t,boolean refresh){if(closed)return;if(busy||SyncService.running){note("Finish or pause the current sync first");return;}busy=true;io.execute(()->{try{if(!closed)t.run();}catch(Exception e){error(e);}finally{ui.post(()->{busy=false;transferMeter.setVisibility(View.GONE);if(visible&&refresh)render();});}});}
    static String privateBase(String link)throws Exception{return PinnedConnection.base(link);}
    void wifiDialog(){String[] choices={"Test connection / update addresses","Scan QR (LAN or Internet)","Sync audio now","Pause sync","Paste secure link (fallback)"};new RelayDialog(this).setTitle("Local or remote secure sync").setItems(choices,(d,i)->{if(i==0)testConnection();else if(i==1)startActivityForResult(new Intent(this,QrActivity.class),48);else if(i==2)syncAudio();else if(i==3){if(SyncService.running)startService(new Intent(this,SyncService.class).setAction("cancel"));}else pairDialog();}).show();}
    void connectionDetails(String raw){final String message=raw.replaceAll("(?i)(pair|pin|relay_device)=[A-Za-z0-9_-]+", "$1=[redacted]");note(message);ui.post(()->{if(!closed)new RelayDialog(this).setTitle("Relay connection").setMessage(message).setPositiveButton("OK",null).setNeutralButton("Copy details",(d,w)->{android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(android.content.ClipData.newPlainText("Relay connection",message));}).show();});}
    void connectInvite(String raw){work(()->{try{note("Checking secure routes to your PC…");String[] invite=PinnedConnection.invite(raw);java.util.List<String> candidates=PinnedConnection.candidates(raw);String origin=RelayRoute.pairRoute(candidates,invite[2]);HttpURLConnection c=connect(origin,"/api/pair",obj("code",invite[1],"name",Build.MODEL),"",invite[2]);try{readJson(c);String cookie=c.getHeaderField("Set-Cookie");if(cookie==null||!cookie.startsWith("relay_device="))throw new IOException("Pairing did not return a session");RelayRoute.remember(lib.prefs,origin,invite[2],cookie.split(";",2)[0],true);lib.prefs.edit().putString("relayAddresses",new JSONArray(candidates).toString()).commit();}finally{c.disconnect();}note("Connected securely • "+origin);try{RelayRoute.resolve(lib.prefs,true);syncMetadata();note("Connected securely • ready to receive");}catch(Exception e){connectionDetails("Pairing saved successfully. Initial sync failed; use Test connection to retry.\n"+e.getMessage());}if(BuildConfig.FULL)ui.post(()->{if(!closed)discover();});}catch(Exception e){connectionDetails(e.getMessage()==null?e.toString():e.getMessage());}});}
    void pairDialog(){EditText field=new EditText(this);field.setSingleLine(false);field.setHint("Paste the link from your computer");new RelayDialog(this).setTitle("Manual secure connection").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Connect",(d,w)->connectInvite(field.getText().toString())).show();}
    android.net.wifi.p2p.WifiP2pManager directManager;android.net.wifi.p2p.WifiP2pManager.Channel directChannel;boolean directOwned=false;int directEpoch=0;
    void directDialog(){if(!getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI_DIRECT)){note("Wi-Fi Direct is not supported on this phone. Use USB or Bluetooth.");return;}String permission=Build.VERSION.SDK_INT>=33?"android.permission.NEARBY_WIFI_DEVICES":"android.permission.ACCESS_FINE_LOCATION";if(checkSelfPermission(permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{permission},56);return;}try{if(directManager==null){directManager=(android.net.wifi.p2p.WifiP2pManager)getSystemService(WIFI_P2P_SERVICE);if(directManager==null)throw new IOException("Wi-Fi Direct unavailable");directChannel=directManager.initialize(this,getMainLooper(),()->{directOwned=false;directChannel=null;directManager=null;});}if(directOwned){showDirectGroup(++directEpoch,0);return;}if(directChannel==null)throw new IOException("Wi-Fi Direct channel unavailable");directManager.requestGroupInfo(directChannel,g->{if(g!=null){note("A Wi-Fi Direct group is already active. Disconnect it in Android settings before creating Relay's group.");return;}new RelayDialog(this).setTitle("Create private Wi-Fi Direct group?").setMessage("Windows can join the phone's DIRECT network using the displayed password. This is a nearby connection, not internet sharing. Your PC may temporarily lose normal Wi-Fi access. Keep Relay open.").setNegativeButton("Cancel",null).setPositiveButton("Create",(d,w)->createDirect()).show();});}catch(Exception e){error(e);}}
    void createDirect(){try{directManager.createGroup(directChannel,new android.net.wifi.p2p.WifiP2pManager.ActionListener(){public void onSuccess(){directOwned=true;showDirectGroup(++directEpoch,0);}public void onFailure(int reason){note("Wi-Fi Direct could not create a group ("+reason+"). Enable Wi-Fi and try again, or use USB.");}});}catch(Exception e){error(e);}}
    void showDirectGroup(int epoch,int attempt){if(closed||!directOwned||epoch!=directEpoch||directChannel==null)return;try{directManager.requestGroupInfo(directChannel,g->{if(closed||epoch!=directEpoch)return;if(g==null||!g.isGroupOwner()||g.getPassphrase()==null){if(attempt<12)ui.postDelayed(()->showDirectGroup(epoch,attempt+1),500);else{note("Wi-Fi Direct group was not ready. Stop the group and retry.");stopDirect();}return;}new RelayDialog(this).setTitle("Wi-Fi Direct · join from PC").setMessage("Network: "+g.getNetworkName()+"\nPassword: "+g.getPassphrase()+"\n\nOn Windows join this DIRECT network using Wi-Fi settings. In Relay Desktop refresh the pairing QR, then scan it here. If necessary permit Relay TCP 8766 only on this trusted direct connection. Keep this group active until sync finishes.").setNegativeButton("Stop group",(d,w)->stopDirect()).setNeutralButton("Close (keep active)",null).setPositiveButton("Scan QR",(d,w)->startActivityForResult(new Intent(this,QrActivity.class),48)).show();});}catch(Exception e){error(e);}}
    void stopDirect(){directEpoch++;if(directOwned&&directManager!=null&&directChannel!=null)try{directManager.removeGroup(directChannel,new android.net.wifi.p2p.WifiP2pManager.ActionListener(){public void onSuccess(){directOwned=false;note("Wi-Fi Direct stopped");}public void onFailure(int r){note("Could not stop group; disconnect Wi-Fi Direct in Android settings.");}});}catch(Exception e){error(e);}}
    private NearbyBluetooth nearbyReceiver;
    android.bluetooth.BluetoothAdapter btAdapter(){android.bluetooth.BluetoothManager m=(android.bluetooth.BluetoothManager)getSystemService(BLUETOOTH_SERVICE);return m==null?null:m.getAdapter();}
    boolean btPermission(){return Build.VERSION.SDK_INT<31||checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    void bluetoothSetup(){if(!btPermission()){requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT},57);return;}try{android.bluetooth.BluetoothAdapter a=btAdapter();if(a==null||!a.isEnabled()){note("Turn on Bluetooth and pair your PC in system settings first");startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));return;}ArrayList<android.bluetooth.BluetoothDevice> paired=new ArrayList<>(a.getBondedDevices());if(paired.isEmpty()){note("Pair your computer in system Bluetooth settings first");startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));return;}String[] names=new String[paired.size()+1];for(int i=0;i<paired.size();i++){android.bluetooth.BluetoothDevice d=paired.get(i);names[i]=d.getName()+" • "+d.getAddress();}names[paired.size()]="Disable automatic Bluetooth sync";new RelayDialog(this).setTitle("Trust your computer for Relay sync").setItems(names,(d,i)->{stopNearby();if(i==paired.size()){lib.prefs.edit().remove("nearbyPC").apply();note("Bluetooth sync disabled");}else{lib.prefs.edit().putString("nearbyPC",paired.get(i).getAddress()).commit();startNearby();}}).setNegativeButton("Cancel",null).show();}catch(Exception e){error(e);}}
    void stopNearby(){if(nearbyReceiver!=null){nearbyReceiver.close();nearbyReceiver=null;}}
    void startNearby(){if(closed||!visible||nearbyReceiver!=null||!btPermission())return;String trusted=lib.prefs.getString("nearbyPC", "");if(trusted.isEmpty())return;try{android.bluetooth.BluetoothAdapter a=btAdapter();if(a==null||!a.isEnabled())return;nearbyReceiver=new NearbyBluetooth(a,trusted,new NearbyBluetooth.Host(){
        public boolean reserve()throws Exception{FutureTask<Boolean> task=new FutureTask<>(()->{if(closed||!visible||busy||SyncService.running)return false;busy=true;return true;});ui.post(task);try{return task.get(5,TimeUnit.SECONDS);}catch(Exception e){task.cancel(false);throw e;}}
        public void release(){ui.post(()->{busy=false;if(!closed){transferMeter.setVisibility(View.GONE);if(visible)render();}});}
        public JSONObject inventory()throws Exception{return OfflineExchange.inventory(lib);}
        public File temp(){return lib.temp();}
        public void checkSpace(long n)throws Exception{lib.checkFree(n);}
        public int importFile(File file)throws Exception{int n=importBundle(Uri.fromFile(file));String inbox=lib.prefs.getString("inbox", "");if(!inbox.isEmpty())try{OfflineExchange.writeInbox(MainActivity.this,lib,Uri.parse(inbox));}catch(Exception ignored){}return n;}
        public void progress(long n,long total,long ms){transferProgress("Bluetooth sync",n,total,ms);}
        public void status(String s){note(s);}
    });nearbyReceiver.start();}catch(Exception e){error(e);}}
    void receiveDialog(){String[] choices={"Set up USB sync (once)","Set up / change Bluetooth computer (once)","Check USB inbox now","More transfer options"};new RelayDialog(this).setTitle("One-time sync setup • keep Relay open").setItems(choices,(d,i)->{if(i==0)chooseInbox();else if(i==1)bluetoothSetup();else if(i==2)scanInbox(true);else advancedReceive();}).show();}
    void advancedReceive(){String[] choices={"Open received ZIP","Export phone inventory (JSON)","Bluetooth settings","Wi-Fi Direct (experimental)","Sync over paired network"};new RelayDialog(this).setTitle("Advanced transfers").setItems(choices,(d,i)->{if(i==0)openBundle();else if(i==1){Intent file=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Relay-library.json");startActivityForResult(file,55);}else if(i==2)startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));else if(i==3)directDialog();else syncAudio();}).show();}
    final Runnable inboxWatch=new Runnable(){public void run(){if(closed||!visible)return;if(!busy&&!SyncService.running&&!lib.prefs.getString("inbox", "").isEmpty())scanInbox(false);ui.postDelayed(this,5000);}};
    void watchInbox(){ui.removeCallbacks(inboxWatch);ui.postDelayed(inboxWatch,5000);}
    void chooseInbox(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,Uri.parse("content://com.android.externalstorage.documents/document/primary%3AMusic"));startActivityForResult(i,49);}
    void openBundle(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,50);}
    String inboxName(Uri u)throws Exception{try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){return c!=null&&c.moveToFirst()?c.getString(0):"";}}
    private String lastInboxStamp=null;
    void scanInbox(boolean manual){String saved=lib.prefs.getString("inbox","");if(saved.isEmpty()){if(manual)chooseInbox();return;}if(busy)return;work(()->{Uri tree=Uri.parse(saved),children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,OfflineExchange.folderId(tree));ArrayList<Uri> bundles=new ArrayList<>(),requests=new ArrayList<>();String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME};try(Cursor c=getContentResolver().query(children,cols,null,null,null)){if(c==null)throw new IOException("Receiving folder is unavailable. Choose it again.");while(c.moveToNext()&&bundles.size()<100){String n=c.getString(1);if(n!=null&&n.matches("Relay-transfer-[a-f0-9]{12}\\.zip"))bundles.add(DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)));else if(n!=null&&n.matches("Relay-request-[a-f0-9]{12}\\.json")&&requests.size()<20)requests.add(DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0)));}}int total=0;String err="";for(Uri u:bundles){try{total+=importBundle(u);lib.prefs.edit().putString("lastReceived",inboxName(u)).commit();try{DocumentsContract.deleteDocument(getContentResolver(),u);}catch(Exception e){err="Bundle saved but Android did not allow deleting the original.";}}catch(Exception e){err=e.getMessage();}}for(Uri request:requests){try{OfflineExchange.exportRequested(this,lib,tree,request,inboxName(request));}catch(Exception e){err=e.getMessage();}}String stamp=lib.prefs.getString("tracks", "");if(manual||!bundles.isEmpty()||!requests.isEmpty()||!stamp.equals(lastInboxStamp)){try{OfflineExchange.writeInbox(this,lib,tree);lastInboxStamp=stamp;}catch(Exception e){err="Inventory not saved: "+e.getMessage();}}if(manual||!bundles.isEmpty()){note(total+" new tracks received"+(err==null||err.isEmpty()?"":" • "+err));ui.post(()->{if(visible&&!closed)render();});}},false);}
    void receiveBundle(Uri u){if(u!=null)work(()->{int n=importBundle(u);String tree=lib.prefs.getString("inbox","");if(!tree.isEmpty())try{OfflineExchange.writeInbox(this,lib,Uri.parse(tree));}catch(Exception ignored){}note("Received "+n+" new tracks • ready offline. You may delete the original ZIP.");});}
    void handleIncoming(Intent i){if(i==null)return;Uri u=null;if(Intent.ACTION_VIEW.equals(i.getAction()))u=i.getData();else if(Intent.ACTION_SEND.equals(i.getAction()))u=i.getParcelableExtra(Intent.EXTRA_STREAM);if(u!=null&&"content".equals(u.getScheme())){final Uri file=u;new RelayDialog(this).setTitle("Receive Relay music?").setMessage("Import this music bundle into your offline library. Only open bundles you trust.").setNegativeButton("Cancel",null).setPositiveButton("Receive",(d,w)->receiveBundle(file)).show();}}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);handleIncoming(i);}
    int importBundle(Uri uri)throws Exception{int count=0;try(InputStream raw=getContentResolver().openInputStream(uri)){if(raw==null)throw new IOException("Unable to open bundle");try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw,32768))){ZipEntry header=zip.getNextEntry();if(header==null||!header.getName().equals("relay.json"))throw new IOException("Not a Relay music bundle");ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] b=new byte[32768];int n;while((n=zip.read(b))!=-1){if(data.size()+n>2_000_000)throw new IOException("Bundle manifest too large");data.write(b,0,n);}JSONObject manifest=new JSONObject(data.toString("UTF-8"));JSONArray rows=manifest.getJSONArray("tracks");if(manifest.optBoolean("additive")&&!lib.prefs.getString("nearbyId", "").equals(manifest.optString("deviceId")))throw new IOException("USB bundle belongs to another Relay edition");if(!"relay-music-1".equals(manifest.optString("format"))||rows.length()>500||(rows.length()==0&&manifest.optJSONArray("metadata")==null))throw new IOException("Invalid Relay bundle");zip.closeEntry();for(int k=0;k<rows.length();k++){JSONObject row=rows.getJSONObject(k);String id=row.getString("id"),entry=row.getString("entry"),hash=row.getString("sha256");long expected=row.getLong("size");if(id.isEmpty()||id.length()>2048||!entry.matches("audio/[0-9]{4}\\.[a-z0-9]+")||!hash.matches("[a-f0-9]{64}")||expected<=0||expected>500_000_000L)throw new IOException("Invalid bundle track");ZipEntry ze=zip.getNextEntry();if(ze==null||!entry.equals(ze.getName()))throw new IOException("Bundle is incomplete; retry after transfer finishes");boolean duplicate=lib.has(id)&&(manifest.optBoolean("additive")||(lib.audio(id).length()==expected&&OfflineExchange.hash(lib.audio(id)).equals(hash)));if(!duplicate&&expected>lib.budget()-lib.used()+(lib.has(id)?lib.audio(id).length():0))throw new IOException("Not enough storage for remaining tracks; increase limit and Receive again");File tmp=duplicate?null:lib.temp();long done=0,start=SystemClock.elapsedRealtime(),last=0;java.security.MessageDigest sha=java.security.MessageDigest.getInstance("SHA-256");try{if(!duplicate)lib.checkFree(expected);try(OutputStream out=duplicate?null:new FileOutputStream(tmp)){while((n=zip.read(b))!=-1){done+=n;if(done>expected)throw new IOException("Bundle size mismatch");sha.update(b,0,n);if(out!=null)out.write(b,0,n);long now=SystemClock.elapsedRealtime();if(now-last>750){transferProgress(row.optString("title","Audio"),done,expected,now-start);last=now;}}}StringBuilder actual=new StringBuilder();for(byte x:sha.digest())actual.append(String.format(Locale.ROOT,"%02x",x&255));if(done!=expected||!hash.equals(actual.toString()))throw new IOException("Incomplete or damaged bundle; retry after transfer finishes");if(!duplicate){synchronized(Library.LOCK){if(!manifest.optBoolean("additive")||!lib.has(id)){lib.commit(row,tmp,false);count++;}}}zip.closeEntry();}finally{if(tmp!=null)tmp.delete();}}ZipEntry end=zip.getNextEntry();if(end==null||!end.getName().equals("relay.complete"))throw new IOException("Bundle transfer not finished");int marker=0;while(marker<8){int r=zip.read(b,marker,8-marker);if(r<0)break;marker+=r;}if(marker!=8||!new String(b,0,8,StandardCharsets.UTF_8).equals("complete")||zip.read()!=-1)throw new IOException("Invalid bundle completion marker");zip.closeEntry();if(zip.getNextEntry()!=null)throw new IOException("Unexpected bundle contents");OfflineExchange.merge(lib,manifest.optJSONArray("metadata"));}}return count;}
    HttpURLConnection connect(String host,String path,JSONObject body,String cookie,String pin)throws Exception{HttpURLConnection c=PinnedConnection.open(host,path,pin);c.setReadTimeout(path.equals("/api/mp3")?3600000:90000);if(!cookie.isEmpty())c.setRequestProperty("Cookie",cookie);if(body!=null){byte[] data=body.toString().getBytes(StandardCharsets.UTF_8);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setFixedLengthStreamingMode(data.length);try(OutputStream o=c.getOutputStream()){o.write(data);}}return c;}
    HttpURLConnection request(String path,JSONObject body)throws Exception{String host=lib.prefs.getString("host",""),cookie=lib.prefs.getString("cookie",""),pin=lib.prefs.getString("pin","");if(host.isEmpty()||cookie.isEmpty()||pin.isEmpty())throw new IOException("Re-pair with your PC using a secure link first");return connect(RelayRoute.resolve(lib.prefs,false),path,body,cookie,pin);}
    JSONObject readJson(HttpURLConnection c)throws Exception{int code=c.getResponseCode();InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();if(in==null)throw new IOException("Relay HTTP "+code);ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream a=in){byte[] b=new byte[8192];int n;while((n=a.read(b))!=-1){if(out.size()+n>5_000_000)throw new IOException("Response too large");out.write(b,0,n);}}JSONObject j=new JSONObject(out.toString("UTF-8"));if(code<200||code>=300)throw new IOException(j.optString("error","Relay HTTP "+code));return j;}
    JSONObject json(String path,JSONObject body)throws Exception{HttpURLConnection c=request(path,body);try{return readJson(c);}finally{c.disconnect();}}
    void syncMetadata()throws Exception{JSONObject j=json("/api/sync",obj("rows",lib.syncRows()));JSONArray a=j.optJSONArray("rows");if(a!=null)lib.merge(a);}
    void testConnection(){searchIO.execute(()->{try{String origin=RelayRoute.resolve(lib.prefs,true);JSONObject j=json("/api/connection",null);connectionDetails("Connected • "+origin+" • "+j.optInt("shares")+" tracks shared");}catch(Exception e){connectionDetails(e.getMessage()==null?e.toString():e.getMessage());}});}
    void selectSharedSongs(){if(lib.prefs.getString("host","").isEmpty()){wifiDialog();return;}work(()->{JSONArray shares=json("/api/audio-shares",null).optJSONArray("tracks");ArrayList<JSONObject> rows=new ArrayList<>();ArrayList<String> names=new ArrayList<>();HashSet<String> seen=new HashSet<>();if(shares!=null)for(int i=0;i<shares.length();i++){JSONObject t=shares.optJSONObject(i);if(t==null)continue;String id=t.optString("id");if(id.isEmpty()||lib.has(id)||!seen.add(id))continue;rows.add(t);names.add(t.optString("title","Audio")+" — "+t.optString("artist"));}ui.post(()->{if(closed||!visible)return;if(rows.isEmpty()){note("No missing shared songs. Share songs from your computer first.");return;}boolean[] checked=new boolean[rows.size()];new RelayDialog(this).setTitle("Choose songs to receive").setMultiChoiceItems(names.toArray(new String[0]),checked,(d,i,v)->checked[i]=v).setNegativeButton("Cancel",null).setPositiveButton("Transfer selected",(d,w)->{for(int i=0;i<checked.length;i++)if(checked[i])saveShare(rows.get(i));}).show();});});}
    void browseShares(){searchGeneration++;visualPage=false;updateVisual();work(()->{JSONArray a=json("/api/audio-shares",null).optJSONArray("tracks");ui.post(()->{tab="shared";remote=a==null?new JSONArray():a;render();});note("Select a shared track to save offline");});}
    void syncAudio(){if(SyncService.running){note(SyncService.message);return;}if(busy){note("Finish the current operation first");return;}if(lib.prefs.getString("host","").isEmpty()){wifiDialog();return;}startForegroundService(new Intent(this,SyncService.class));note("Sync started • keep Relay connected");}

    void saveShare(JSONObject r){enqueueDownload(r.optString("id",r.optString("key")),r.optString("title","Shared audio"),()->{receive(r,"/api/audio-share?key="+r.getString("key"),null,true);note("Saved offline • "+r.optString("title"));});}
    void find(){compactHeader(false,false);if(BuildConfig.FULL&&localTab()){librarySearch.setText(search.getText().toString());render();return;}if(BuildConfig.FULL){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);search.clearFocus();}String q=search.getText().toString().trim();if(q.isEmpty())return;if(q.length()>200){note("Search must be 200 characters or less");return;}if(BuildConfig.FULL&&!CoverArt.connected(this)){groupField=groupValue="";showFullLibrary("all");librarySearch.setText(q);note("Offline • searching music on this phone");return;}runDiscovery(q,false);}
    private String activeSearchQuery="";private int requestedSearchLimit=60;private boolean loadingMoreResults=false,canLoadMoreResults=false;private Button moreResults;private int resultPage=0; private LinearLayout resultControls; private Button prevResults,nextResults,selectResults,bulkRemove;private LinearLayout savedActions;private Button savedAll,savedGroup,savedDelete;private TextView savedCount;private boolean selectingSaved=false;private final LinkedHashSet<String> selectedSaved=new LinkedHashSet<>(); private TextView resultPageText;
    void addResultControls(){resultControls=row();prevResults=btn("‹",()->moveResultPage(-1));nextResults=btn("›",()->moveResultPage(1));resultPageText=text("",12,MUTED);resultPageText.setGravity(Gravity.CENTER);weighted(resultControls,prevResults);weighted(resultControls,resultPageText);weighted(resultControls,nextResults);selectResults=btn("Select",this::selectMultipleResults);weighted(resultControls,selectResults);moreResults=btn("Load more",this::loadMoreResults);weighted(resultControls,moreResults);root.addView(resultControls);resultControls.setVisibility(View.GONE);bulkRemove=btn("Select songs",()->{selectingSaved=!selectingSaved;if(!selectingSaved)selectedSaved.clear();render();});root.addView(bulkRemove);bulkRemove.setVisibility(View.GONE);savedActions=col();LinearLayout top=row();savedCount=text("0 selected",13,MUTED);weighted(top,savedCount);savedAll=btn("Select all",()->{for(JSONObject t:adapter.rows){String id=t.optString("id");if(savedEligible(id))selectedSaved.add(id);}render();});weighted(top,savedAll);weighted(top,btn("Clear",()->{selectedSaved.clear();render();}));savedActions.addView(top);LinearLayout bottom=row();savedGroup=btn("Add to…",()->bulkGroupType(new ArrayList<>(selectedSaved)));weighted(bottom,savedGroup);savedDelete=btn("Remove",()->confirmRemoval(new ArrayList<>(selectedSaved)));weighted(bottom,savedDelete);savedActions.addView(bottom);root.addView(savedActions);savedActions.setVisibility(View.GONE);}
    boolean savedEligible(String id){DownloadItem job=downloadItems.get(id);return indexed(id)&&!DeviceMusic.isDevice(id)&&(job==null||job.finished);}
    boolean savedSelectionPage(){return !visualPage&&(tab.equals("saved")||tab.equals("all"));}
    void refreshSavedSelection(){if(selectingSaved)compactHeader(false,false);if(bulkRemove==null||savedActions==null)return;boolean page=savedSelectionPage();if(!page){selectingSaved=false;selectedSaved.clear();}selectedSaved.removeIf(id->!savedEligible(id));bulkRemove.setVisibility(page&&!browse.saved.isEmpty()?View.VISIBLE:View.GONE);bulkRemove.setText(selectingSaved?"Done selecting":"Select songs");savedActions.setVisibility(page&&selectingSaved?View.VISIBLE:View.GONE);long selectedBytes=0;for(String id:selectedSaved)selectedBytes+=browse.lengths.getOrDefault(id,0L);savedCount.setText(selectedSaved.size()+" selected · "+mb(selectedBytes));savedGroup.setEnabled(!selectedSaved.isEmpty());savedDelete.setEnabled(!selectedSaved.isEmpty());}
    void savedTrackMore(String id){ArrayList<String> actions=new ArrayList<>(Arrays.asList(lib.get(id).optBoolean("favorite")?"Remove favorite":"Favorite","Add to playlist","Move to folder","Edit track details"));if(!DeviceMusic.isDevice(id))actions.add("Remove saved audio");if(!videoId(lib.get(id)).isEmpty()){actions.add("Stream online");if(BuildConfig.FULL)actions.add("Repair / download complete song");}if(BuildConfig.FULL){actions.add("Play next");actions.add("Add to queue");}actions.add("Separate vocals & instrumental");new RelayDialog(this).setTitle(lib.get(id).optString("title","Song")).setItems(actions.toArray(new String[0]),(d,i)->{String action=actions.get(i);if(action.equals("Separate vocals & instrumental")){splitSong(id);return;}if(action.equals("Play next")||action.equals("Add to queue")){enqueue520(id,action.equals("Play next"));return;}if(i==0){lib.patch(id,"favorite",!lib.get(id).optBoolean("favorite"));render();}else if(i==1)chooseGroup("playlists",id);else if(i==2)chooseGroup("folder",id);else if(i==3)editDetails(id);else if(action.equals("Remove saved audio"))confirmRemoval(Collections.singletonList(id));else if(action.equals("Stream online"))playOnline(lib.get(id),false);else saveStandalone(lib.get(id));}).setNegativeButton("Close",null).show();}
    void bulkGroupType(ArrayList<String> ids){if(ids.isEmpty())return;new RelayDialog(this).setTitle("Organize "+ids.size()+" songs").setItems(new String[]{"Add to playlist","Move to folder"},(d,i)->bulkChooseGroup(i==0?"playlists":"folder",ids)).setNegativeButton("Cancel",null).show();}
    void bulkChooseGroup(String field,ArrayList<String> ids){ArrayList<String> names=new ArrayList<>(groupNames(field));if(field.equals("folder"))names.add(0,"No folder");names.add("+ Create new");new RelayDialog(this).setTitle(field.equals("folder")?"Move to folder":"Add to playlist").setItems(names.toArray(new String[0]),(d,i)->{if(i==names.size()-1){EditText input=new EditText(this);input.setSingleLine(true);new RelayDialog(this).setTitle("Create group").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Create",(a,b)->{String name=input.getText().toString().trim();if(name.isEmpty()||name.length()>80||name.contains(",")){note("Use 1–80 characters without commas");return;}TreeSet<String> groups=groupNames(field);groups.add(name);lib.prefs.edit().putStringSet("groups:"+field,groups).apply();applyBulkGroup(field,name,ids);}).show();}else applyBulkGroup(field,field.equals("folder")&&i==0?"":names.get(i),ids);}).setNegativeButton("Cancel",null).show();}
    void applyBulkGroup(String field,String name,List<String> ids){try{ArrayList<String> available=new ArrayList<>();for(String id:new LinkedHashSet<>(ids))if(savedEligible(id))available.add(id);int count=lib.organizeSaved(available,field,name);render();note(count+" songs updated");}catch(Exception e){error(e);}}
    void moveResultPage(int delta){resultPage=Math.max(0,Math.min(Math.max(0,(remote.length()-1)/20),resultPage+delta));render();list.setSelection(0);}
    void confirmRemoval(List<String> requested){if(requested.contains(PlaybackService.currentId)){note("Stop the currently playing track before removing it.");return;}ArrayList<String> ids=new ArrayList<>();for(String id:new LinkedHashSet<>(requested)){DownloadItem job=downloadItems.get(id);if(lib.has(id)&&!DeviceMusic.isDevice(id)&&(job==null||job.finished))ids.add(id);}if(ids.isEmpty()){note("No saved songs available to remove");return;}String title=ids.size()==1?"Remove "+lib.get(ids.get(0)).optString("title","song")+"?":"Remove "+ids.size()+" selected songs?";new RelayDialog(this).setTitle(title).setMessage("Remove offline audio from this device? Other devices and original imported files are not affected.").setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->{int count=0;for(String id:ids){try{DownloadItem job=downloadItems.get(id);if(!id.equals(PlaybackService.currentId)&&lib.has(id)&&!DeviceMusic.isDevice(id)&&(job==null||job.finished)){lib.remove(id);selectedSaved.remove(id);count++;}}catch(Exception e){error(e);}}render();note("Removed "+count+" saved songs");}).show();}
    void selectSavedForRemoval(){ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();for(JSONObject t:browse.saved){String id=t.optString("id");DownloadItem job=downloadItems.get(id);if(!DeviceMusic.isDevice(id)&&!id.equals(PlaybackService.currentId)&&(job==null||job.finished)){ids.add(id);labels.add(t.optString("title","Song"));}}if(ids.isEmpty()){note("No saved songs available to remove");return;}boolean[] checked=new boolean[ids.size()];new RelayDialog(this).setTitle("Select songs to remove (excluding current track)").setMultiChoiceItems(labels.toArray(new String[0]),checked,(d,i,v)->checked[i]=v).setNegativeButton("Cancel",null).setPositiveButton("Review removal",(d,w)->{ArrayList<String> selected=new ArrayList<>();for(int i=0;i<checked.length;i++)if(checked[i])selected.add(ids.get(i));if(!selected.isEmpty())confirmRemoval(selected);}).show();}
    void selectMultipleResults(){
        ArrayList<JSONObject> choices=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();HashSet<String> seen=new HashSet<>();
        for(int i=0;i<remote.length();i++){JSONObject t=remote.optJSONObject(i);if(t==null)continue;String id=videoId(t);DownloadItem active=downloadItems.get("yt-"+id);if(id.isEmpty()||lib.has("yt-"+id)||active!=null&&!active.finished||!seen.add(id))continue;choices.add(t);labels.add(t.optString("title","Audio")+" — "+t.optString("artist"));}
        if(choices.isEmpty()){note("No unsaved tracks to select");return;}
        boolean[] checked=new boolean[choices.size()];LinearLayout body=col();inset(body,12);LinearLayout bar=row();TextView count=text("0 selected",14,TEXT);weighted(bar,count);body.addView(bar);ListView options=new ListView(this);options.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);options.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_multiple_choice,labels));
        Runnable refresh=()->{int n=0;for(boolean b:checked)if(b)n++;count.setText(n+" selected");};weighted(bar,btn("Select all",()->{Arrays.fill(checked,true);for(int i=0;i<checked.length;i++)options.setItemChecked(i,true);refresh.run();}));weighted(bar,btn("Clear",()->{Arrays.fill(checked,false);options.clearChoices();options.requestLayout();options.invalidateViews();refresh.run();}));options.setOnItemClickListener((parent,v,i,id)->{checked[i]=options.isItemChecked(i);refresh.run();});body.addView(options,new LinearLayout.LayoutParams(-1,dp(Math.min(400,Math.max(160,getResources().getConfiguration().screenHeightDp-250)))));
        AlertDialog dialog=new RelayDialog(this).setTitle("Select downloads").setView(body).setNegativeButton("Cancel",null).setPositiveButton("Download selected",null).show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{ArrayList<JSONObject> selected=new ArrayList<>();for(int i=0;i<checked.length;i++)if(checked[i])selected.add(choices.get(i));if(selected.isEmpty()){note("Select at least one track");return;}if(selected.size()>128-downloadsRunning-waitingDownloads.size()){count.setText("Queue limit: "+Math.max(0,128-downloadsRunning-waitingDownloads.size()));return;}dialog.dismiss();new RelayDialog(this).setTitle("Save "+selected.size()+" tracks?").setMessage("Continue only for audio you are authorized to download.").setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{for(JSONObject t:selected){if(BuildConfig.FULL)queueStandalone(t);else queueViaPC(t);}}).show();});
    }
    boolean musicCandidate(JSONObject t){return MusicDiscovery.accept(t.optString("title"),t.optString("artist"),t.optString("musicCategory"),t.optBoolean("musicTrack"));}
    JSONArray musicRows(JSONArray rows){JSONArray out=new JSONArray();for(int i=0;i<rows.length();i++){JSONObject t=rows.optJSONObject(i);if(t!=null&&musicCandidate(t))out.put(t);}return out;}
    private int discoveryRound=0;
    void discover(){
        PlaybackService.flushListening();
        if(BuildConfig.FULL&&!CoverArt.connected(this)){showFullLibrary("all");note("Offline • saved and local music are available");return;}
        if(!BuildConfig.FULL){runDiscovery("focus music mix",true);return;}
        mixTicket++;warmingMix=false;waitingForMix=-1;
        ArrayList<String> artists=ListeningStats.favoriteArtists(this),anchors=ListeningStats.favoriteVideos(this);
        LinkedHashSet<String> seedSet=new LinkedHashSet<>();
        if(!artists.isEmpty())seedSet.add(artists.get(Math.floorMod(discoveryRound,artists.size())));ArrayList<JSONObject> savedForYou=new ArrayList<>(browse.saved);HashMap<String,Integer> downloadedArtists=new HashMap<>();for(JSONObject t:savedForYou){String a=t.optString("artist").trim();if(!a.isEmpty())downloadedArtists.put(a,downloadedArtists.getOrDefault(a,0)+(t.optBoolean("favorite")?4:1));}ArrayList<String> downloadSeeds=new ArrayList<>(downloadedArtists.keySet());downloadSeeds.sort((a,b)->Integer.compare(downloadedArtists.get(b),downloadedArtists.get(a)));if(!downloadSeeds.isEmpty())seedSet.add(downloadSeeds.get(Math.floorMod(discoveryRound,downloadSeeds.size())));
        try{JSONArray queries=new JSONArray(lib.prefs.getString("recentQueries","[]"));for(int i=0;i<Math.min(queries.length(),3);i++){String q=queries.optString(i).trim();if(MusicDiscovery.query(q))seedSet.add(q);}}catch(Exception ignored){}
        ArrayList<String> seeds=new ArrayList<>(seedSet);if(seeds.size()>4)seeds=new ArrayList<>(seeds.subList(0,4));if(seeds.isEmpty())seeds.add("instrumental electronic");discoveryRound++;
        final ArrayList<String> queries=seeds;final int gen=++searchGeneration;
        visualPage=false;updateVisual();tab="discover";activeSearchQuery="";loadingMoreResults=false;canLoadMoreResults=false;resultPage=0;remote=readyMix;render();note("Finding a mix of artists and music…");
        searchIO.execute(()->{ArrayList<JSONArray> groups=new ArrayList<>();HashSet<String> known=new HashSet<>(ListeningStats.heardVideos(this));for(JSONObject t:lib.saved())known.add(t.optString("id").replaceFirst("^yt-",""));
            for(String seed:queries){if(closed||gen!=searchGeneration)return;try{JSONArray rows=Standalone.search(this,seed.substring(0,Math.min(165,seed.length()))+" music",32);if(rows!=null){groups.add(rows);if(groups.size()==1){JSONArray early=musicRows(rows);ui.post(()->{if(!closed&&gen==searchGeneration&&early.length()>0&&remote.length()==0&&cacheMix(early)){remote=readyMix;render();note("Adding more artists…");}});}}}catch(Exception ignored){}}
            for(String anchor:anchors.subList(0,Math.min(2,anchors.size())))if(!closed&&gen==searchGeneration)try{JSONArray rows=Standalone.channelLatest(this,anchor);if(rows!=null)groups.add(rows);}catch(Exception ignored){}
            JSONObject library=lib.metadata();
            ArrayList<String> old=forgotten(library,new ListeningStats(this).tracks);
            LinkedHashSet<String> candidates=new LinkedHashSet<>(old.subList(0,Math.min(2,old.size())));
            candidates.addAll(ListeningStats.mostPlayedIds(this));
            JSONArray mixed=new JSONArray();HashMap<String,Integer> counts=new HashMap<>();for(String id:candidates){if(mixed.length()>=3)break;JSONObject t=library.optJSONObject(id);if(t==null)continue;String v=videoId(t);if(v.isEmpty()||!musicCandidate(t))continue;String artist=t.optString("artist","Unknown").trim().toLowerCase(Locale.ROOT);if(counts.getOrDefault(artist,0)>=2)continue;try{JSONObject row=new JSONObject(t.toString());row.put("recommendReason",old.contains(id)?"Forgotten favourite":"Frequently played");row.put("id",v);row.put("youtubeId",v);mixed.put(row);counts.put(artist,counts.getOrDefault(artist,0)+1);known.add(v);}catch(Exception ignored){}}int[] pos=new int[groups.size()];boolean remaining=true;while(remaining&&mixed.length()<30){remaining=false;for(int g=0;g<groups.size()&&mixed.length()<30;g++){JSONArray rows=groups.get(g);while(pos[g]<rows.length()){remaining=true;JSONObject t=rows.optJSONObject(pos[g]++);if(t==null)continue;String id=t.optString("id").replaceFirst("^yt-",""),artist=t.optString("artist",t.optString("channelId","Unknown")).trim().toLowerCase(Locale.ROOT);int n=counts.containsKey(artist)?counts.get(artist):0;if(id.isEmpty()||known.contains(id)||n>=2||!musicCandidate(t))continue;known.add(id);counts.put(artist,n+1);mixed.put(t);break;}}}
            ui.post(()->{if(closed||gen!=searchGeneration)return;
                if(!cacheMix(mixed)&&remote.length()>0){note("Showing previous recommendations");return;}
                remote=readyMix;resultPage=0;render();note(remote.length()+" recommended tracks • A mix of familiar and new artists");if(discoveryLabel!=null)discoveryLabel.setText("FOR YOU · MIXED DISCOVERIES");});
        });
    }
    private final SearchMemo searchMemo=new SearchMemo();
    void discoverChannel(String id){if(BuildConfig.FULL&&!CoverArt.connected(this)){showFullLibrary("all");note("Offline • saved and local music are available");return;}visualPage=false;updateVisual();final int gen=++searchGeneration;tab="discover";activeSearchQuery="";loadingMoreResults=false;canLoadMoreResults=false;resultPage=0;remote=new JSONArray();render();note("Finding new uploads from your favorite channels…");searchIO.execute(()->{try{JSONArray found=BuildConfig.FULL?Standalone.channelLatest(this,id):json("/api/channel-latest?video="+id,null).optJSONArray("results");HashSet<String> known=new HashSet<>(ListeningStats.heardVideos(this));for(JSONObject t:lib.saved())known.add(t.optString("id").replaceFirst("^yt-",""));JSONArray filtered=new JSONArray();if(found!=null)for(int i=0;i<found.length();i++){JSONObject t=found.optJSONObject(i);if(t!=null&&musicCandidate(t)&&known.add(t.optString("id")))filtered.put(t);}ui.post(()->{if(closed||gen!=searchGeneration)return;remote=filtered;render();note(filtered.length()+" new-to-you channel uploads • Play online or Save offline");if(discoveryLabel!=null)discoveryLabel.setText("FOR YOU · FAVORITE CHANNELS");if(filtered.length()==0){ArrayList<String> artists=ListeningStats.favoriteArtists(this);runDiscovery(artists.isEmpty()?"focus music":artists.get(0)+" music",true);}});}catch(Exception e){ui.post(()->{if(!closed&&gen==searchGeneration){ArrayList<String> artists=ListeningStats.favoriteArtists(this);runDiscovery((artists.isEmpty()?"focus music":artists.get(0)+" music"),true);}});}});}
    void runDiscovery(String q,boolean suggested){if(BuildConfig.FULL&&!CoverArt.connected(this)){showFullLibrary("all");note("Offline • saved and local music are available");return;}visualPage=false;updateVisual();final int gen=++searchGeneration;tab=suggested?"discover":"search";activeSearchQuery=suggested?"":q;requestedSearchLimit=BuildConfig.FULL?20:60;loadingMoreResults=false;canLoadMoreResults=false;resultPage=0;remote=new JSONArray();render();note(suggested?"Finding related mixes…":BuildConfig.FULL?"Searching on this phone…":"Searching on your PC…");if(discoveryLabel!=null)discoveryLabel.setText(suggested?"FOR YOU · "+q:"SEARCH RESULTS");queryIO.execute(()->{try{if(closed||gen!=searchGeneration)return;String network=String.valueOf(((android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE)).getActiveNetwork());String key=network+"|"+q.trim().toLowerCase(Locale.ROOT);String memo=searchMemo.get(key,SystemClock.elapsedRealtime());JSONArray found=memo==null?(BuildConfig.FULL?Standalone.search(this,q,20):json("/api/search?limit=60&q="+URLEncoder.encode(q,"UTF-8"),null).optJSONArray("results")):new JSONArray(memo);if(memo==null&&found!=null&&found.length()>0)searchMemo.put(key,found.toString(),SystemClock.elapsedRealtime());ui.post(()->{if(closed||gen!=searchGeneration)return;tab=suggested?"discover":"search";remote=found==null?new JSONArray():suggested?musicRows(found):found;if(BuildConfig.FULL&&!suggested&&musicRows(remote).length()>0)rememberSearch(q);canLoadMoreResults=!suggested&&remote.length()>=requestedSearchLimit;render();if(!suggested)warmFirst(remote);note(remote.length()+" "+(suggested?"recommended mixes":"search results")+" • Play online or Save offline");});}catch(Exception e){RelayRoute.invalidate();ui.post(()->{if(!closed&&gen==searchGeneration){error(e);if(BuildConfig.FULL&&!suggested){openUnfilteredLibrary("all");librarySearch.setText(q);note("Online search unavailable • showing matching saved music");}else if(BuildConfig.FULL&&suggested&&!lib.saved().isEmpty()){openUnfilteredLibrary("saved");note("Discover unavailable • saved music");}}});}});}

    void loadMoreResults(){if(!tab.equals("search")||activeSearchQuery.isEmpty()||loadingMoreResults||!canLoadMoreResults||requestedSearchLimit>=300)return;
        final String q=activeSearchQuery;final int gen=searchGeneration,limit=Math.min(300,requestedSearchLimit+60);loadingMoreResults=true;render();note("Loading more YouTube results…");queryIO.execute(()->{try{JSONArray found=BuildConfig.FULL?Standalone.search(this,q,limit):json("/api/search?limit="+limit+"&q="+URLEncoder.encode(q,"UTF-8"),null).optJSONArray("results");ui.post(()->{if(closed||gen!=searchGeneration||!tab.equals("search")||!q.equals(activeSearchQuery))return;int before=remote.length();HashSet<String> ids=new HashSet<>();for(int i=0;i<before;i++){JSONObject t=remote.optJSONObject(i);if(t!=null)ids.add(t.optString("id"));}if(found!=null)for(int i=0;i<found.length();i++){JSONObject t=found.optJSONObject(i);if(t!=null&&!t.optString("id").isEmpty()&&ids.add(t.optString("id")))remote.put(t);}requestedSearchLimit=limit;loadingMoreResults=false;canLoadMoreResults=limit<300&&found!=null&&found.length()>=limit&&remote.length()>before;if(remote.length()>before)resultPage=before/20;render();list.setSelection(0);note(remote.length()>before?remote.length()+" YouTube results loaded":"No more unique YouTube results");});}catch(Exception e){ui.post(()->{if(!closed&&gen==searchGeneration&&q.equals(activeSearchQuery)){loadingMoreResults=false;render();error(e);}});}});
    }
    void saveSearch(JSONObject r){if(BuildConfig.FULL){if(!lib.prefs.getString("cookie","").isEmpty()){new RelayDialog(this).setTitle("Download using…").setItems(new String[]{"This phone","Paired PC"},(d,i)->{if(i==0)saveStandalone(r);else saveViaPC(r);}).show();}else saveStandalone(r);return;}saveViaPC(r);}
    void saveViaPC(JSONObject r){new RelayDialog(this).setTitle("Save authorized audio").setMessage("Download authorized audio only. Keep your PC on.").setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->queueViaPC(r)).show();}
    void queueViaPC(JSONObject r){enqueueDownload("yt-"+videoId(r),r.optString("title","Audio"),()->{String vid=videoId(r);if(vid.isEmpty())throw new IOException("Invalid video ID");JSONObject row=obj("id","yt-"+vid,"youtubeId",vid,"title",r.optString("title"),"artist",r.optString("artist"),"duration",r.optDouble("duration"),"published",r.optString("published"),"musicCategory",r.optString("musicCategory"),"musicTrack",r.optBoolean("musicTrack"));String id=UUID.randomUUID().toString().replace("-","");DownloadItem item=downloadContext.get();java.util.concurrent.atomic.AtomicBoolean progressDone=new java.util.concurrent.atomic.AtomicBoolean();poll.execute(()->pollProgress(id,item,progressDone));try{receive(row,"/api/mp3",obj("id",vid,"quality",128,"limit",Math.min(500,lib.prefs.getInt("budget",250)),"authorized",true,"job",id,"provider","local","mode","auto","supported",new JSONArray(Arrays.asList("audio/webm","audio/ogg","audio/mp4","audio/mpeg"))),true);}finally{progressDone.set(true);}note("Saved offline • "+row.optString("title"));});}
    void saveStandalone(JSONObject r){if(!CoverArt.connected(this)){note("Internet required to download or repair music");return;}new RelayDialog(this).setTitle("Save / repair authorized audio").setMessage("Download authorized audio only. Existing copy stays until verified.").setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->queueStandalone(r)).show();}
    void queueStandalone(JSONObject r){if(!CoverArt.connected(this)){note("Internet required to download music");return;}enqueueDownload("yt-"+videoId(r),r.optString("title","Audio"),()->{
        String vid=videoId(r);if(vid.isEmpty())throw new IOException("Invalid video ID");
        String id="yt-"+vid;if(id.equals(PlaybackService.currentId)&&!PlaybackService.online&&lib.has(id))throw new IOException("Stop the saved track before repairing it.");
        lib.checkFree(0);long limit=Math.min(lib.budget(),lib.destination().getUsableSpace()-64*Library.MB);if(limit<=0)throw new IOException("Phone storage is low");
        File stage=new File(lib.destination(),"download-"+UUID.randomUUID());if(!stage.mkdir())throw new IOException("Cannot create download folder");
        try{long began=SystemClock.elapsedRealtime();boolean fast=lib.prefs.getBoolean("fastDownload",false);note("Resolving audio source…"+(fast?" • smaller audio preferred":""));JSONObject m=Standalone.download(this,vid,stage,limit,(percent,eta,line)->{String rate=DownloadStatus.rateLabel(line);if(percent>=0)note("Downloading • "+Math.round(percent)+"%"+(rate.isEmpty()?"":" • "+rate)+(eta>0?" • "+fmt(eta)+" remaining":""));else note("Resolving / preparing • "+fmt((SystemClock.elapsedRealtime()-began)/1000.0));});long fetched=SystemClock.elapsedRealtime();
            double expected=m.optDouble("duration",0);if(expected<=0)expected=r.optDouble("expectedDuration",r.optDouble("duration",0));
            JSONObject row=obj("id",id,"youtubeId",vid,"title",r.optString("title"),"artist",r.optString("artist"),"duration",expected,"codec",m.optString("codec"),"kbps",m.optDouble("kbps",0),"published",r.optString("published"),"musicCategory",r.optString("musicCategory"),"musicTrack",r.optBoolean("musicTrack"));
            note("Checking complete audio…");lib.commit(row,new File(m.getString("file")),true);note("Saved offline • "+row.optString("title")+" • fetch "+fmt((fetched-began)/1000.0)+" • check "+fmt((SystemClock.elapsedRealtime()-fetched)/1000.0));
        }finally{File[] files=stage.listFiles();if(files!=null)for(File f:files)f.delete();stage.delete();}
    });}
    void pollProgress(String id,DownloadItem item,java.util.concurrent.atomic.AtomicBoolean done){while(!closed&&!done.get()){try{if(!visible){Thread.sleep(3000);continue;}JSONObject j=json("/api/progress?job="+id,null);String stage=j.optString("stage");if(!stage.equals("transferring")){String p=j.isNull("percent")?"":String.format(Locale.ROOT," • %.0f%%",j.optDouble("percent",0));downloadProgress(item,stage.replace('_',' ')+p+(j.optDouble("eta",0)>0?" • "+fmt(j.optDouble("eta"))+" remaining":""));}}catch(InterruptedException e){return;}catch(Exception ignored){}try{Thread.sleep(3000);}catch(InterruptedException e){return;}}}
    void receive(JSONObject row,String path,JSONObject body,boolean evict)throws Exception{HttpURLConnection c=request(path,body);File tmp=lib.temp();try{int code=c.getResponseCode();if(code!=200){readJson(c);throw new IOException("Relay HTTP "+code);}long expected=c.getContentLengthLong();if(expected>lib.budget())throw new IOException("Track exceeds your storage limit");String info=c.getHeaderField("X-Relay-Audio");if(info!=null){JSONObject m=new JSONObject(info).optJSONObject("output");if(m!=null){row.put("kbps",m.optDouble("kbps",0));row.put("codec",m.optString("codec"));}}try(InputStream in=c.getInputStream()){copy(in,tmp,expected,row.optString("title","Audio"));}lib.commit(row,tmp,evict);}finally{c.disconnect();tmp.delete();}}
    void transferProgress(String title,long n,long total,long elapsed){if(closed)return;final int percent=total>0?(int)Math.min(1000,1000*n/total):0;final double rate=n*1000.0/Math.max(1,elapsed);String msg=title+" • "+mb(n)+(total>0?" / "+mb(total)+" • "+(percent/10)+"%":"")+(n>0?String.format(Locale.ROOT," • %.2f MB/s",rate/1e6):"")+(total>n&&rate>0?" • "+fmt((total-n)/rate)+" left":"");DownloadItem item=downloadContext.get();if(item!=null){downloadProgress(item,msg);return;}ui.post(()->{if(closed||!visible)return;status.setText(msg);transferMeter.setVisibility(View.VISIBLE);transferMeter.setIndeterminate(total<=0);if(total>0)transferMeter.setProgress(percent);});}
    void copy(InputStream in,File out,long expected,String title)throws Exception{long n=0,last=0,nextCheck=0,start=SystemClock.elapsedRealtime();transferProgress(title,0,expected,0);lib.checkFree(expected>0?expected:0);try(OutputStream f=new FileOutputStream(out)){byte[] b=new byte[32768];int k;while((k=in.read(b))!=-1){n+=k;if(n>lib.budget())throw new IOException("Audio exceeds storage budget");if(n>=nextCheck){lib.checkFree(k);nextCheck=n+1024*1024;}f.write(b,0,k);long now=SystemClock.elapsedRealtime();if(now-last>750){transferProgress(title,n,expected,now-start);last=now;}}}if(n==0||expected>0&&expected!=n)throw new IOException("Audio transfer incomplete");transferProgress(title,n,expected,SystemClock.elapsedRealtime()-start);}
    void importFile(){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);startActivityForResult(i,9);}
    @Override protected void onActivityResult(int req,int res,Intent data){super.onActivityResult(req,res,data);
        if(req==1610){
            if(res==RESULT_OK&&data!=null&&data.getClipData()!=null){
                ArrayList<Uri> files=new ArrayList<>();
                for(int k=0;k<data.getClipData().getItemCount();k++)files.add(data.getClipData().getItemAt(k).getUri());
                importUris(files);
            }
            return;
        }
        if(req==1602&&res==RESULT_OK&&data!=null&&data.getData()!=null){savePortrait(data.getData());return;}if(res==RESULT_OK&&data!=null){if(req==80&&data.getData()!=null){Uri tree=data.getData();try{getContentResolver().takePersistableUriPermission(tree,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));work(()->note("Verified "+SharedMusic.exportAll(lib,OfflineExchange.childFolder(this,tree,"Relay"))+" shared tracks"));}catch(Exception e){error(e);}return;}if(req==79&&BuildConfig.FULL&&data.getData()!=null){Uri uri=data.getData();work(()->{String name="Playlist.json";try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())name=c.getString(0);}try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Cannot open playlist");JSONArray lists=PlaylistImport.parse(ReleaseUpdates.read(in,5000000),name);if(!lib.prefs.edit().putString("playlistImportQueue",lists.toString()).commit())throw new IOException("Cannot save import queue");}ui.post(this::playlistImportDialog);});return;}if(req==61&&data.getData()!=null){Uri target=data.getData();try{getContentResolver().takePersistableUriPermission(target,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));}catch(Exception ignored){}work(()->{LibraryBackup.write(this,lib,target);note("Music backup saved. Keep this ZIP; you can now retry the update.");ui.post(()->new RelayDialog(this).setTitle("Backup saved").setMessage("Keep the ZIP outside Relay. You can now check for updates.").setPositiveButton("OK",null).show());});return;}if(req==59&&data.getData()!=null){String id=lyricsImportId;lyricsImportId="";if(!id.isEmpty())work(()->{try(InputStream in=getContentResolver().openInputStream(data.getData());ByteArrayOutputStream out=new ByteArrayOutputStream()){if(in==null)throw new IOException("Cannot read lyrics file");byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>400000)throw new IOException("Lyrics file too large");out.write(bytes,0,n);}String value=new String(out.toByteArray(),StandardCharsets.UTF_8);if(value.length()>100000||value.indexOf(0)>=0)throw new IOException("Choose a UTF-8 text or LRC file");lib.prefs.edit().putString("lyrics:"+id,value).apply();note("Lyrics saved offline");}});return;}if(req==48){String raw=data.getStringExtra("link");if(raw!=null)connectInvite(raw);return;}if(req==49&&data.getData()!=null){Uri u=data.getData();try{getContentResolver().takePersistableUriPermission(u,data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));Uri inbox=OfflineExchange.childFolder(this,u,"Relay Inbox");lib.prefs.edit().putString("inbox",inbox.toString()).commit();lastInboxStamp=null;scanInbox(true);watchInbox();}catch(Exception e){error(e);}return;}if(req==55&&data.getData()!=null){Uri target=data.getData();work(()->{OfflineExchange.write(this,lib,target);note("Inventory exported. Load it in Relay Desktop before your next transfer.");});return;}if(req==50){receiveBundle(data.getData());return;}if(req==51&&BuildConfig.FULL){Uri tree=data.getData();if(tree!=null)searchIO.execute(()->{try{ArrayList<Uri> found=new ArrayList<>();collectMusic(tree,DocumentsContract.getTreeDocumentId(tree),found,0);ui.post(()->importUris(found));}catch(Exception e){error(e);}});return;}}if(req!=9||res!=RESULT_OK||data==null)return;ArrayList<Uri> files=new ArrayList<>();ClipData clip=data.getClipData();if(clip!=null){for(int i=0;i<clip.getItemCount();i++){Uri u=clip.getItemAt(i).getUri();if(u!=null&&!files.contains(u))files.add(u);}}else if(data.getData()!=null)files.add(data.getData());importUris(files);}
    void importUris(ArrayList<Uri> files){if(files.isEmpty())return;
        work(()->{int saved=0,skipped=0;String lastError="";for(Uri uri:files){if(closed)break;File tmp=null;try{String name="Imported audio";long expected=-1;try(Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE},null,null,null)){if(c!=null&&c.moveToFirst()){if(!c.isNull(0))name=c.getString(0);if(!c.isNull(1))expected=c.getLong(1);}}
            String title=name.replaceFirst("(?i)\\.(mp3|m4a|aac|webm|ogg|opus|wav|flac|audio)$","");java.util.regex.Matcher m=java.util.regex.Pattern.compile("^Relay (yt-[A-Za-z0-9_-]{11}) -- (.+)$").matcher(title);String id=null;if(m.matches()){id=m.group(1);title=m.group(2);if(lib.has(id)){skipped++;continue;}}else if(title.startsWith("Relay -- "))title=title.substring(9);
            long remaining=lib.budget()-lib.used();if(expected>remaining)throw new IOException("Not enough library space; increase Storage or remove tracks");tmp=lib.temp();try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Unable to open audio file");copy(in,tmp,expected>0?expected:-1,title);}if(id==null){java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(tmp)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)hash.update(b,0,n);}StringBuilder key=new StringBuilder();for(byte b:hash.digest())key.append(String.format(Locale.ROOT,"%02x",b&255));id="local-"+key;if(lib.has(id)){skipped++;continue;}}
            JSONObject row=obj("id",id,"title",title,"artist","Imported audio");if(BuildConfig.FULL&&DocumentsContract.isDocumentUri(this,uri)){try{String doc=DocumentsContract.getDocumentId(uri);int slash=doc.lastIndexOf('/');if(slash>=0)row.put("folder",doc.substring(0,slash));}catch(Exception ignored){}}if(id.startsWith("yt-"))row.put("youtubeId",id.substring(3));lib.commit(row,tmp,false);saved++;
        }catch(Exception e){skipped++;lastError=e.getMessage()==null?e.toString():e.getMessage();}finally{if(tmp!=null)tmp.delete();}}ui.post(()->{tab="saved";render();});note("Imported "+saved+" • skipped "+skipped+(lastError.isEmpty()?"":" • "+lastError));});}
    boolean musicPermission(){return checkSelfPermission(Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_AUDIO":"android.permission.READ_EXTERNAL_STORAGE")==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    void refreshDeviceMusic(){if(!musicPermission()){if(!DeviceMusic.list().isEmpty()){DeviceMusic.clear();Library.revision.incrementAndGet();render();}return;}if(localScanRunning)return;localScanRunning=true;searchIO.execute(()->{try{DeviceMusic.scan(getApplicationContext());Library.revision.incrementAndGet();ui.post(()->{if(!closed&&visible&&localTab())render();});}catch(Exception ignored){}finally{ui.post(()->localScanRunning=false);}});}
    void scanDeviceMusic(){String permission=Build.VERSION.SDK_INT>=33?"android.permission.READ_MEDIA_AUDIO":"android.permission.READ_EXTERNAL_STORAGE";if(checkSelfPermission(permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{permission},53);return;}groupField=groupValue="";if(librarySearch!=null)librarySearch.setText("");showFullLibrary("local");if(localScanRunning){note("Scanning phone…");return;}localScanRunning=true;note("Scanning audio indexed by Android…");searchIO.execute(()->{try{DeviceMusic.scan(getApplicationContext());Library.revision.incrementAndGet();ui.post(()->{if(!closed){if(visible&&localTab())render();note("Found "+DeviceMusic.list().size()+" local audio files • no copies made");}});}catch(Exception e){error(e);}finally{ui.post(()->localScanRunning=false);}});}

    void chooseMusicFolder(){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),51);}
    void collectMusic(Uri tree,String id,ArrayList<Uri> out,int depth)throws Exception{if(depth>20||out.size()>=5000)return;Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_DISPLAY_NAME};try(Cursor c=getContentResolver().query(children,cols,null,null,null)){if(c==null)return;while(c.moveToNext()&&out.size()<5000){String doc=c.getString(0),mime=c.getString(1),name=c.getString(2);if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime))collectMusic(tree,doc,out,depth+1);else if((mime!=null&&mime.startsWith("audio/"))||(name!=null&&name.matches("(?i).*\\.(mp3|m4a|wav|flac|ogg|opus|aac|webm)$")))out.add(DocumentsContract.buildDocumentUriUsingTree(tree,doc));}}}
    boolean matchesGroup(JSONObject t){if(groupField.equals("playlists")){for(String p:t.optString("playlists").split(","))if(p.trim().equals(groupValue))return true;return false;}return t.optString(groupField,"Unknown").equals(groupValue);}
    void organize(){String[] labels={"All tracks","Artist","Album","Date","Folder","Playlist","Sort by name","Sort by artist","Sort by album","Sort by date"};String[] fields={"","artist","album","date","folder","playlists","title","artist","album","date"};new RelayDialog(this).setTitle("Organize library").setItems(labels,(d,n)->{if(n>=6){sortField=fields[n];showFullLibrary("all");return;}groupField=fields[n];groupValue="";if(n==0){showFullLibrary("all");return;}TreeSet<String> set=new TreeSet<>();if(n==4||n==5)set.addAll(groupNames(fields[n]));for(JSONObject t:browse.history){if(!indexed(t.optString("id")))continue;if(n==5){for(String q:t.optString("playlists").split(","))if(!q.trim().isEmpty())set.add(q.trim());}else set.add(t.optString(groupField,"Unknown"));}String[] values=set.toArray(new String[0]);new RelayDialog(this).setTitle(labels[n]).setItems(values,(dialog,i)->{groupValue=values[i];showFullLibrary("all");}).setNegativeButton("Cancel",null).show();}).show();}
    TreeSet<String> groupNames(String field){TreeSet<String> names=new TreeSet<>(lib.prefs.getStringSet("groups:"+field,Collections.emptySet()));for(JSONObject t:browse.history){if(!indexed(t.optString("id")))continue;String value=t.optString(field);if(field.equals("playlists")){for(String part:value.split(","))if(!part.trim().isEmpty())names.add(part.trim());}else if(!value.isEmpty())names.add(value);}return names;}
    void trackActions(String id){JSONObject track=lib.get(id);ArrayList<String> actions=new ArrayList<>(Arrays.asList("Add to playlist","Move to folder","Edit track details"));if(BuildConfig.FULL&&!videoId(track).isEmpty())actions.add("Repair / download complete song");new RelayDialog(this).setTitle(track.optString("title","Track")).setItems(actions.toArray(new String[0]),(d,i)->{if(i==3)saveStandalone(track);else if(i==2)editDetails(id);else chooseGroup(i==0?"playlists":"folder",id);}).show();}
    void newGroup(String field,String id){EditText input=new EditText(this);input.setSingleLine(true);input.setHint(field.equals("playlists")?"Playlist name":"Folder name");new RelayDialog(this).setTitle("Create "+(field.equals("playlists")?"playlist":"folder")).setView(input).setNegativeButton("Cancel",null).setPositiveButton("Create",(d,w)->{String name=input.getText().toString().trim();if(name.isEmpty()||name.length()>80||name.contains(",")){note("Use a name of 1–80 characters without commas");return;}TreeSet<String> names=groupNames(field);names.add(name);lib.prefs.edit().putStringSet("groups:"+field,names).apply();if(id!=null){if(field.equals("folder"))lib.patch(id,field,name);else{TreeSet<String> chosen=new TreeSet<>();for(String part:lib.get(id).optString(field).split(","))if(!part.trim().isEmpty())chosen.add(part.trim());chosen.add(name);lib.patch(id,field,String.join(", ",chosen));}}else{groupField=field;groupValue=name;showFullLibrary("all");}render();}).show();}
    void chooseGroup(String field,String id){String[] names=groupNames(field).toArray(new String[0]);AlertDialog.Builder b=new RelayDialog(this).setTitle(field.equals("playlists")?"Add to playlists":"Move to folder").setNegativeButton("Cancel",null).setNeutralButton("Create new",(d,w)->newGroup(field,id));if(field.equals("folder")){String[] options=new String[names.length+1];options[0]="No folder";System.arraycopy(names,0,options,1,names.length);b.setItems(options,(d,i)->{lib.patch(id,field,i==0?"":names[i-1]);render();});}else{HashSet<String> existing=new HashSet<>();for(String part:lib.get(id).optString(field).split(","))existing.add(part.trim());boolean[] checked=new boolean[names.length];for(int i=0;i<names.length;i++)checked[i]=existing.contains(names[i]);b.setMultiChoiceItems(names,checked,(d,i,on)->checked[i]=on).setPositiveButton("Done",(d,w)->{ArrayList<String> selected=new ArrayList<>();for(int i=0;i<names.length;i++)if(checked[i])selected.add(names[i]);lib.patch(id,field,String.join(", ",selected));render();});}b.show();}
    void editDetails(String id){JSONObject t=lib.get(id);LinearLayout box=col();inset(box,16);String[] fields={"title","artist","album","date"};EditText[] inputs=new EditText[fields.length];for(int i=0;i<fields.length;i++){box.addView(text(fields[i]+(i==5?" (comma-separated)":""),12,SLATE));EditText input=new EditText(this);input.setSingleLine(true);input.setText(t.optString(fields[i]));box.addView(input);inputs[i]=input;}ScrollView scroll=new ScrollView(this);scroll.addView(box);new RelayDialog(this).setTitle("Track details").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{for(int i=0;i<fields.length;i++)lib.patch(id,fields[i],inputs[i].getText().toString().trim());render();}).show();}
    void refreshSongSoundUi(){if(songVolumeSlider!=null)songVolumeSlider.setProgress(lib.prefs.getInt("volumePercent",100));if(songSpeedSlider!=null&&!speedDragging)songSpeedSlider.setProgress(Math.max(0,Math.min(30,(lib.prefs.getInt("speedPercent",100)-50)/5)));if(songPitchButton!=null)songPitchButton.setText(SpeedPolicy.label(lib.prefs.getInt("speedMode",0)));}
    void saveSongSound(){if(SongSound.save(lib.prefs,PlaybackService.currentId))note("Sound settings saved for this song");else note("Play a song first or retry saving settings");}
    void resetSongSound(){if(SongSound.reset(lib.prefs,PlaybackService.currentId)){refreshSongSoundUi();command("songSoundRefresh",0);note("Original sound restored · 1× · no reverb");}else note("No active song to reset");}
    SeekBar soundSlider(LinearLayout box,String name,int min,int max,int value,String unit){
        TextView label=text("",14,TEXT);box.addView(label);SeekBar bar=new SeekBar(this);
        bar.setMax(max-min);bar.setContentDescription(name);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar b,int n,boolean user){label.setText(name+"   "+(n+min)+unit);}
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
        });
        label.setText(name+"   "+value+unit);bar.setProgress(value-min);
        box.addView(bar,new LinearLayout.LayoutParams(-1,dp(42)));return bar;
    }
    Switch soundSwitch(LinearLayout box,String title,String key,boolean initial){
        Switch sw=new Switch(this);sw.setText(title);sw.setTextColor(TEXT);sw.setMinHeight(dp(48));
        sw.setChecked(lib.prefs.getBoolean(key,initial));box.addView(sw);return sw;
    }
    void effectsDialog(){
        LinearLayout box=col();inset(box,18);ScrollView scroll=new ScrollView(this);scroll.addView(box);
        Switch enable=soundSwitch(box,"8D sound","spatialOn",false);
        box.addView(text(BuildConfig.FULL?"Use stereo headphones to hear sound move around you.":"Use stereo headphones. Lite rotates the volume of each channel.",13,SLATE));
        gap(box,10);LinearLayout presets=row();box.addView(presets);
        gap(box,12);
        SeekBar width=soundSlider(box,"Width",0,100,lib.prefs.getInt("spatialWidth",72),"%");
        SeekBar period=soundSlider(box,"Time per turn",3,30,lib.prefs.getInt("spatialPeriod",10)," s");
        SeekBar depth=soundSlider(box,"Depth",0,100,lib.prefs.getInt("spatialDepth",55),"%");
        Switch reverse=soundSwitch(box,"Reverse direction","spatialReverse",false);
        gap(box,8);
        LinearLayout roomBox=BuildConfig.FULL?box:col();
        SeekBar wet=soundSlider(roomBox,"Echo reverb",0,100,lib.prefs.getInt("reverbPercent",0),"%");
        Switch level=soundSwitch(roomBox,"Match track volume","normalizeAudio",true);
        int[][] values={{42,18,28,10},{72,10,55,20},{94,5,85,30}};
        String[] labels={"Drift","Orbit","Spin"};
        for(int i=0;i<3;i++){
            final int[] v=values[i];
            weighted(presets,fullButton(labels[i],()->{enable.setChecked(true);width.setProgress(v[0]);period.setProgress(v[1]-3);depth.setProgress(v[2]);wet.setProgress(v[3]);},false));
        }
        new RelayDialog(this).setTitle("Audio effects").setView(scroll).setPositiveButton("Apply",(d,w)->{
            lib.prefs.edit().putBoolean("spatialOn",enable.isChecked()).putInt("spatialWidth",width.getProgress())
                .putInt("spatialPeriod",period.getProgress()+3).putInt("spatialDepth",depth.getProgress())
                .putBoolean("spatialReverse",reverse.isChecked()).putBoolean("normalizeAudio",level.isChecked())
                .putInt("reverbPercent",wet.getProgress()).apply();
            if(!PlaybackService.currentId.isEmpty())command("effects",0);
        }).setNegativeButton("Cancel",null).show();
    }
    int lyricShift(String id){return lib.prefs.getInt("lyricsDelay:"+id,0);}
    // Keep at most one finished background draft in memory, separate from saved lyrics.
    private String readyDraftId="",readyDraft="";
    void lyricsDialog(){String id=PlaybackService.currentId;if(id.isEmpty()){note("Play a track first");return;}String key="lyrics:"+id;LinearLayout box=col();inset(box,12);TextView line=text("",20,MINT);box.addView(line);TextView captionStatus=text(lib.prefs.getString("captionSource:"+id,"Video captions may not match song lyrics."),12,SLATE);box.addView(captionStatus);EditText input=new EditText(this);input.setGravity(Gravity.TOP);input.setMinLines(4);input.setMaxLines(8);input.setTextColor(TEXT);input.setHintTextColor(SLATE);input.setText(lib.prefs.getString(key,""));input.setHint("Lyrics or LRC text");box.addView(input);
        TextView timingLabel=text("",14,TEXT);box.addView(timingLabel);
        LinearLayout timingRow=row();box.addView(timingRow);
        int[] shift={lyricShift(id)};
        Runnable updateShift=()->timingLabel.setText(String.format(Locale.getDefault(),"Lyric timing   %+.1f s",shift[0]/1000f));
        updateShift.run();
        for(String label:new String[]{"Earlier","Reset","Later"})weighted(timingRow,fullButton(label,()->{
            shift[0]=label.equals("Reset")?0:Math.max(-10000,Math.min(10000,shift[0]+(label.equals("Earlier")?-100:100)));
            updateShift.run();
        },false));
        gap(box,8);
        Button importLyrics=fullButton("Import lyrics / LRC file",()->{},false);box.addView(importLyrics);Button generate=fullButton(input.length()>0?"Regenerate on paired PC":"Generate captions on paired PC",()->{},false);box.addView(generate);
        Button local=fullButton(input.length()>0?"Regenerate AI lyrics on phone":"AI lyrics on this phone",()->{},false);
        if(BuildConfig.FULL){
            box.addView(local);
            if(readyDraftId.equals(id)&&!readyDraft.isEmpty()){
                String result=readyDraft;
                Button review=fullButton("Review finished AI draft",()->{
                    Runnable show=()->{input.setText(result);input.setTag(result);captionStatus.setText("AI draft · review and tap Save");};
                    if(input.length()==0)show.run();
                    else new RelayDialog(this).setTitle("Replace editor text?").setMessage("Saved lyrics stay intact until you tap Save.").setNegativeButton("Cancel",null).setPositiveButton("Review draft",(d,w)->show.run()).show();
                },true);
                box.addView(review);
            }
        }
        ScrollView editorScroll=new ScrollView(this);editorScroll.addView(box);
        CheckBox autoSpeech=new CheckBox(this);autoSpeech.setText("Generate missing captions on paired PC");autoSpeech.setChecked(lib.prefs.getBoolean("autoPcCaptions",false));autoSpeech.setOnCheckedChangeListener((button,enabled)->{lib.prefs.edit().putBoolean("autoPcCaptions",enabled).apply();if(enabled)captionAttempts.remove(id);});box.addView(autoSpeech);AlertDialog dialog=new RelayDialog(this).setTitle("Lyrics • "+PlaybackService.title).setView(editorScroll).setPositiveButton("Save",(d,w)->{String value=input.getText().toString();if(value.length()<=1500000){
    android.content.SharedPreferences.Editor edit=lib.prefs.edit().putString(key,value).putInt("lyricsDelay:"+id,shift[0]);
    if(value.equals(input.getTag()))edit.putString("captionSource:"+id,"AI lyrics · Whisper on this phone");
    if(id.equals(readyDraftId)&&readyDraft.equals(input.getTag())){readyDraftId="";readyDraft="";}
    else if(!value.equals(lib.prefs.getString(key,"")))edit.putString("captionSource:"+id,"Edited lyrics");
    edit.apply();
}}).setNegativeButton("Close",null).setNeutralButton("Fetch captions",null).create();dialog.show();importLyrics.setOnClickListener(v->{dialog.dismiss();lyricsImportId=id;startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),59);});String video=videoId(lib.get(id));if(video.isEmpty()&&id.startsWith("yt-"))video=id.substring(3);final String vid=video;Button fetch=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);fetch.setEnabled(CoverArt.connected(this)&&vid.matches("[A-Za-z0-9_-]{11}"));fetch.setOnClickListener(v->{fetch.setEnabled(false);generate.setEnabled(false);captionStatus.setText("Finding English captions…");local.setEnabled(false);String before=lib.prefs.getString(key,""),typed=input.getText().toString();captionIO.execute(()->{try{String value=OfflineCaptions.fetch(lib,"yt-"+vid,true);ui.post(()->{if(!closed&&dialog.isShowing()){String saved=lib.prefs.getString(key,"");if(input.getText().toString().equals(typed)&&(saved.equals(before)||saved.equals(value))){lib.prefs.edit().putString(key,value).putString("captionSource:"+id,"Video captions").apply();input.setText(value);}captionStatus.setText("Video captions • may not be accurate lyrics");local.setEnabled(true);fetch.setEnabled(true);generate.setEnabled(id.matches("yt-[A-Za-z0-9_-]{11}"));}});}catch(Exception e){ui.post(()->{if(dialog.isShowing()){captionStatus.setText(e.getMessage());local.setEnabled(true);fetch.setEnabled(true);generate.setEnabled(id.matches("yt-[A-Za-z0-9_-]{11}"));}});}});});
        generate.setEnabled(id.matches("yt-[A-Za-z0-9_-]{11}"));generate.setOnClickListener(v->{if(!speechLoading.isEmpty()){captionStatus.setText("Another transcription is already running.");return;}speechLoading.add(id);generate.setEnabled(false);fetch.setEnabled(false);captionStatus.setText("Generating AI captions on your PC… This may take several minutes.");String before=lib.prefs.getString(key,""),typed=input.getText().toString();speechIO.execute(()->{try{String value=OfflineCaptions.generateOnPc(lib,id,true);ui.post(()->{if(!closed&&dialog.isShowing()){
            if(input.getText().toString().equals(typed)&&lib.prefs.getString(key,"").equals(before)){
                input.setText(value);captionStatus.setText("PC draft · review and tap Save");generate.setText("Regenerate on paired PC");
            }else captionStatus.setText("Lyrics changed while generating. Your edits were kept.");
            generate.setEnabled(true);fetch.setEnabled(vid.matches("[A-Za-z0-9_-]{11}"));}});}catch(Exception e){ui.post(()->{if(dialog.isShowing()){captionStatus.setText(e.getMessage());generate.setEnabled(true);fetch.setEnabled(vid.matches("[A-Za-z0-9_-]{11}"));}});}finally{ui.post(()->speechLoading.remove(id));}});});java.util.concurrent.atomic.AtomicBoolean cancel=new java.util.concurrent.atomic.AtomicBoolean();
        // The draft is cached even when the editor is dismissed.
        local.setOnClickListener(v->{
            if(speechLoading.contains(id)&&local.getText().toString().startsWith("Cancel")){cancel.set(true);captionStatus.setText("Stopping…");return;}
            if(!lib.has(id)){captionStatus.setText("Save the song first or choose a local audio file.");return;}
            CheckBox redo=new CheckBox(this);redo.setTextColor(TEXT);redo.setText("Regenerate from audio, skipping cached drafts");redo.setChecked(input.length()>0);
            LinearLayout options=col();inset(options,14);
            CheckBox voice=new CheckBox(this);voice.setTextColor(TEXT);voice.setText("Reduce bass for vocal recognition");
            final String[] models={"Tiny · 104 MB","Base · 161 MB","Small · 376 MB"};
            final int[] selected={Math.max(0,Math.min(2,lib.prefs.getInt("whisperSize",0)))};
            Button size=fullButton(models[selected[0]]+"  ▾",()->{},false);
            size.setOnClickListener(b->new RelayDialog(this).setTitle("English lyrics model").setSingleChoiceItems(models,selected[0],(picker,n)->{
                selected[0]=n;size.setText(models[n]+"  ▾");picker.dismiss();
            }).show());
            options.addView(size);options.addView(redo);options.addView(voice);
            new RelayDialog(this).setTitle("On-device lyrics").setView(options)
                .setMessage("English lyrics · Model downloads on first use. You can switch apps during transcription. Review the draft before saving.")
                .setNegativeButton("Cancel",null).setPositiveButton("Generate",(d,w)->{
                    if(!dialog.isShowing()||!speechLoading.isEmpty()||!local.isEnabled()){captionStatus.setText("Wait for the current lookup to finish.");return;}
                    lib.prefs.edit().putInt("whisperSize",selected[0]).apply();
                    final boolean force=redo.isChecked(),filterBass=voice.isChecked();cancel.set(false);speechLoading.add(id);
                    local.setText("Cancel transcription");generate.setEnabled(false);fetch.setEnabled(false);
                    AudioWork.begin(this,false);captionStatus.setText("Preparing speech model…");
                    speechIO.execute(()->{
                        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                        try{
                            String value=PhoneSpeech.run(lib,id,msg->ui.post(()->{AudioWork.report(msg,-1);if(dialog.isShowing()&&!cancel.get())captionStatus.setText(msg);}),cancel,force,filterBass);
                            ui.post(()->{
                                if(closed||cancel.get())return;
                                if(!dialog.isShowing()){readyDraftId=id;readyDraft=value;note("AI draft ready · Open lyrics to review");return;}
                                if(id.equals(readyDraftId)){readyDraftId="";readyDraft="";}
                                if(dialog.isShowing()){
                                Runnable replace=()->{input.setText(value);input.setTag(value);captionStatus.setText("AI draft · review and tap Save");};
                                if(input.length()==0)replace.run();
                                else new RelayDialog(this).setTitle("Review AI lyrics?").setMessage("Replace the text in the editor with the new draft? Saved lyrics stay intact until you tap Save.").setNegativeButton("Keep current",null).setPositiveButton("Review draft",(x,y)->replace.run()).show();
                            }});
                        }catch(Exception|LinkageError|OutOfMemoryError e){
                            ui.post(()->{if(dialog.isShowing())captionStatus.setText("Couldn’t transcribe · "+e.getMessage());});
                        }finally{AudioWork.finish(this,false);ui.post(()->{speechLoading.remove(id);if(dialog.isShowing()){
                            if(cancel.get())captionStatus.setText("Transcription cancelled");
                            local.setText(input.length()>0?"Regenerate AI lyrics on phone":"AI lyrics on this phone");generate.setEnabled(id.matches("yt-[A-Za-z0-9_-]{11}"));
                            fetch.setEnabled(CoverArt.connected(this)&&vid.length()==11);
                        }});}
                    });
                }).show();
        });
        final boolean[] dirty={true};
        input.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int n,int k){}
            public void onTextChanged(CharSequence s,int a,int n,int k){dirty[0]=true;}
            public void afterTextChanged(android.text.Editable s){}
        });
        Runnable update=new Runnable(){ArrayList<LyricCue> rows=new ArrayList<>();public void run(){if(!dialog.isShowing())return;if(id.equals(PlaybackService.currentId)){String active="";double now=(PlaybackService.displayPosition()-shift[0])/1000.0;
        if(dirty[0]){
            dirty[0]=false;rows=parseCues(input.getText().toString());
        }int lo=0,hi=rows.size();while(lo<hi){int mid=(lo+hi)>>>1;if(rows.get(mid).at<=now)lo=mid+1;else hi=mid;}if(lo>0)active=rows.get(lo-1).text;if(!android.text.TextUtils.equals(line.getText(),active))line.setText(active);}ui.postDelayed(this,160);}};ui.post(update);if(fetch.isEnabled()&&input.length()==0&&!id.equals(readyDraftId)&&!speechLoading.contains(id))fetch.performClick();}
        static final class LyricCue { final double at;final String text;LyricCue(double a,String t){at=a;text=t;} }
    void hideInlineLyrics(){if(inlineLyric!=null){inlineLyric.setVisibility(View.GONE);inlineLyric.setTranslationY(0);inlineLyric.setScaleX(1);inlineLyric.setScaleY(1);}if(inlineLyricNext!=null)inlineLyricNext.setVisibility(View.GONE);if(lyricAnimator!=null){lyricAnimator.cancel();lyricAnimator=null;}lyricShownAt=-2;}
    void showLyricLine(String line,double at,boolean timed){
        if(line.equals(lyricShown)&&at==lyricShownAt)return;lyricShown=line;lyricShownAt=at;
        if(lyricAnimator!=null){lyricAnimator.cancel();lyricAnimator=null;}
        inlineLyric.setTranslationY(0);
        if(!timed||line.isEmpty()||lib.prefs.getBoolean("reduceMotion",false)||!android.animation.ValueAnimator.areAnimatorsEnabled()){inlineLyric.setText(line);return;}
        // Timestamps describe whole lines. Draw all words immediately with one short lift.
        inlineLyric.setText(line);
        lyricAnimator=android.animation.ValueAnimator.ofFloat(dp(3),0);
        lyricAnimator.setDuration(150);
        lyricAnimator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        lyricAnimator.addUpdateListener(anim->inlineLyric.setTranslationY((Float)anim.getAnimatedValue()));
        lyricAnimator.start();
    }
    private final Runnable lyricTick=new Runnable(){public void run(){if(!visible||closed)return;refreshTransport();if(BuildConfig.FULL&&visualPage)updateInlineLyrics();ui.postDelayed(this,visualPage&&PlaybackService.playing?80:500);}};
    void toggleLyricsVisibility(){boolean show=!lib.prefs.getBoolean("showLyrics",true);lib.prefs.edit().putBoolean("showLyrics",show).apply();if(!show&&readingLyrics)readLyrics(false);updateInlineLyrics();note(show?"Lyrics on":"Lyrics off");}
    void maybePrefetchCaptions(String id){
        if(!BuildConfig.FULL||!lib.prefs.getBoolean("showLyrics",true)||PlaybackService.loading||!id.matches("yt-[A-Za-z0-9_-]{11}")||!lib.prefs.getString("lyrics:"+id,"").isEmpty()||captionLoading.size()>=2||captionLoading.contains(id)||captionAttempts.getOrDefault(id,0L)>android.os.SystemClock.elapsedRealtime()||Standalone.transferBusy()||!CoverArt.connected(this))return;
        boolean missing=OfflineCaptions.missing(lib,id),auto=lib.prefs.getBoolean("autoPcCaptions",false)&&!lib.prefs.getString("cookie","").isEmpty();
        if(missing&&!auto)return;
        captionAttempts.put(id,android.os.SystemClock.elapsedRealtime()+30000L);while(captionAttempts.size()>128)captionAttempts.remove(captionAttempts.keySet().iterator().next());captionLoading.add(id);
        captionIO.execute(()->{try{OfflineCaptions.fetch(lib,id,false);}catch(OfflineCaptions.Missing e){if(auto)ui.post(()->{if(!closed&&id.equals(PlaybackService.currentId))autoGenerateCaptions(id);});}catch(Exception ignored){}finally{ui.post(()->{captionLoading.remove(id);if(!closed&&id.equals(PlaybackService.currentId)&&visualPage)updateInlineLyrics();});}});
    }
    void autoGenerateCaptions(String id){
        if(!speechLoading.isEmpty()||!lib.prefs.getString("lyrics:"+id,"").trim().isEmpty()||lib.prefs.getLong("speechRetry:"+id,0)>System.currentTimeMillis())return;
        speechLoading.add(id);lib.prefs.edit().putLong("speechRetry:"+id,System.currentTimeMillis()+3600000L).apply();
        speechIO.execute(()->{try{String value=OfflineCaptions.generateOnPc(lib,id);if(lib.prefs.getString("lyrics:"+id,"").trim().isEmpty())lib.prefs.edit().putString("lyrics:"+id,value).putString("captionSource:"+id,"AI-generated captions").apply();}catch(Exception ignored){}finally{ui.post(()->speechLoading.remove(id));}});
    }
    private int lyricGeneration;
    private boolean parsingLyrics;
    private static ArrayList<LyricCue> parseCues(String value){
        ArrayList<LyricCue> parsed=new ArrayList<>();
        java.util.regex.Pattern pattern=java.util.regex.Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]");for(String row:value.split("\\r?\\n")){java.util.regex.Matcher m=pattern.matcher(row);String text=m.replaceAll("").trim();m.reset();while(m.find())try{parsed.add(new LyricCue(Integer.parseInt(m.group(1))*60+Double.parseDouble(m.group(2)),text));}catch(Exception ignored){}}parsed.sort((x,y)->Double.compare(x.at,y.at));
        return parsed;
    }
    private void clearStaleCues(String id){
        if(!id.equals(lyricTrack)||!lyricSource.isEmpty()||parsingLyrics){
            lyricGeneration++;parsingLyrics=false;lyricCues.clear();lyricSource="";lyricTrack=id;
        }
    }
    void updateInlineLyrics(){if(inlineLyric==null)return;if(!lib.prefs.getBoolean("showLyrics",true)||!visualPage||isInPictureInPictureMode()){hideInlineLyrics();return;}String id=PlaybackService.currentId;if(id.isEmpty()){clearStaleCues(id);if(readingLyrics)renderReader(id,"",-1);inlineLyric.setText("");hideInlineLyrics();return;}String key="lyrics:"+id,value=lib.prefs.getString(key,"");if(value.isEmpty()||(value!=lyricSource&&value.trim().isEmpty())){clearStaleCues(id);if(readingLyrics)renderReader(id,"",-1);inlineLyric.setText("");hideInlineLyrics();maybePrefetchCaptions(id);return;}if(!id.equals(lyricTrack)||!value.equals(lyricSource)){lyricTrack=id;lyricSource=value;lyricCues.clear();lyricShownAt=-2;
            int ticket=++lyricGeneration;
            parsingLyrics=value.length()>12000;
            if(parsingLyrics){
                hideInlineLyrics();
                if(readingLyrics)renderReader(id,"Loading lyrics…",-1);
                indexWorker.execute(()->{
                    ArrayList<LyricCue> parsed=parseCues(value);
                    ui.post(()->{
                        if(closed||ticket!=lyricGeneration)return;
                        lyricCues.addAll(parsed);parsingLyrics=false;
                        if(visible&&visualPage)updateInlineLyrics();
                    });
                });
            }else lyricCues.addAll(parseCues(value));
        }
        if(parsingLyrics){if(readingLyrics)renderReader(id,"Loading lyrics…",-1);return;}

        double now=(PlaybackService.displayPosition()-lyricShift(id))/1000.0;int lo=0,hi=lyricCues.size();while(lo<hi){int mid=(lo+hi)/2;if(lyricCues.get(mid).at<=now)lo=mid+1;else hi=mid;}if(readingLyrics){renderReader(id,value,lo-1);return;}boolean timed=!lyricCues.isEmpty();LyricCue cue=lo>0?lyricCues.get(lo-1):null;String line=timed?(cue==null?"":cue.text):value;String next=lo<lyricCues.size()?lyricCues.get(lo).text:"";showLyricLine(line,cue==null?-1:cue.at,timed);inlineLyric.setMaxLines(smallHeight()?1:2);inlineLyric.setVisibility(line.trim().isEmpty()?View.GONE:View.VISIBLE);if(inlineLyricNext!=null){if(!next.contentEquals(inlineLyricNext.getText())){inlineLyricNext.animate().cancel();inlineLyricNext.setText(next);if(!next.isEmpty()&&android.animation.ValueAnimator.areAnimatorsEnabled()){inlineLyricNext.setAlpha(0);inlineLyricNext.setTranslationY(dp(7));inlineLyricNext.animate().alpha(1).translationY(0).setDuration(350).start();}else{inlineLyricNext.setAlpha(1);inlineLyricNext.setTranslationY(0);}}inlineLyricNext.setVisibility(!next.isEmpty()&&getResources().getConfiguration().screenHeightDp>=650?View.VISIBLE:View.GONE);}}
    static int blend(int a,int b,float weight){return Color.rgb((int)(Color.red(a)*(1-weight)+Color.red(b)*weight),(int)(Color.green(a)*(1-weight)+Color.green(b)*weight),(int)(Color.blue(a)*(1-weight)+Color.blue(b)*weight));}
    void tintFull(View v,int color){if(v instanceof Button&&"relay-primary".equals(v.getTag()))v.setBackground(fullShape(color,18));if(v instanceof SeekBar){SeekBar s=(SeekBar)v;s.setThumbTintList(android.content.res.ColorStateList.valueOf(color));if(s.getMax()!=30)s.setProgressTintList(android.content.res.ColorStateList.valueOf(color));}else if(v instanceof ProgressBar)((ProgressBar)v).setProgressTintList(android.content.res.ColorStateList.valueOf(color));if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)tintFull(g.getChildAt(i),color);}}
    private boolean glowActive=false;private int glowColor=0;
    void updateSystemBars(){int color=visualPage?themedColor:INK;getWindow().setStatusBarColor(color);getWindow().setNavigationBarColor(color);int flags=getWindow().getDecorView().getSystemUiVisibility();flags=lightAppearance?flags|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:flags&~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;if(Build.VERSION.SDK_INT>=26)flags=lightAppearance?flags|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:flags&~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;getWindow().getDecorView().setSystemUiVisibility(flags);}
    final class Frost extends android.graphics.drawable.Drawable{
        final android.graphics.Paint pen=new android.graphics.Paint(1);
        public void draw(android.graphics.Canvas canvas){
            android.graphics.Rect b=getBounds();pen.setColor(lightAppearance?0x34296678:0x40dbf8ff);pen.setStrokeWidth(dp(1));
            for(int k=0;k<14;k++){
                float x=b.width()*((k*37+12)%100)/100f,y=b.height()*((k*61+7)%100)/100f,r=dp(3+k%4);
                canvas.save();canvas.rotate(13*k,x,y);
                for(int j=0;j<6;j++){canvas.drawLine(x,y,x+r,y,pen);canvas.drawLine(x+r*.53f,y,x+r*.75f,y-r*.24f,pen);canvas.drawLine(x+r*.53f,y,x+r*.75f,y+r*.24f,pen);canvas.rotate(60,x,y);}canvas.restore();
            }
        }
        public void setAlpha(int alpha){pen.setAlpha(alpha);}public void setColorFilter(android.graphics.ColorFilter f){pen.setColorFilter(f);}public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }
    String shownPage="";
    private GradientDrawable beatSky;
    private boolean samplingBeat;
    private float beatFloor,beatLast,beatLight;
    private long beatGeneration=-1;
    void pulsePreference(){
        new RelayDialog(this).setTitle("Library beat pulse").setSingleChoiceItems(new String[]{"Off","On"},lib.prefs.getBoolean("libraryPulse",true)?1:0,(d,i)->{
            lib.prefs.edit().putBoolean("libraryPulse",i==1).apply();d.dismiss();syncBeat();
        }).setNegativeButton("Cancel",null).show();
    }
    private boolean listInMotion;
    boolean canSampleBeat(){
        return BuildConfig.FULL&&visible&&!closed&&!visualPage&&beatSky!=null&&PlaybackService.playing&&
            lib.prefs.getBoolean("libraryPulse",true)&&!lib.prefs.getBoolean("reduceMotion",false)&&android.animation.ValueAnimator.areAnimatorsEnabled();
    }
    void syncBeat(){
        if(canSampleBeat()){
            if(!samplingBeat){samplingBeat=true;ui.post(beatFrame);}
        }else if(samplingBeat){
            samplingBeat=false;ui.removeCallbacks(beatFrame);
            beatLight=beatFloor=beatLast=0;
            if(beatSky!=null)beatSky.setAlpha(0);
            if(!visualPage)PlaybackService.spectrumActive(false);
        }
    }
    final Runnable beatFrame=new Runnable(){
        public void run(){
            if(!canSampleBeat()){syncBeat();return;}
            if(beatGeneration!=PlaybackService.captureGeneration){beatGeneration=PlaybackService.captureGeneration;beatLight=beatFloor=beatLast=0;}
            float low=PlaybackService.libraryBass();
            float kick=SpectrumSignal.clamp((low-Math.max(.045f,beatFloor*1.08f)) * 3.6f + Math.max(0,low-beatLast)*1.25f);
            beatLast=low;beatFloor+=(low-beatFloor)*.095f;
            beatLight=Math.max(kick,beatLight*.76f);
            int alpha=Math.round(beatLight*(lightAppearance?43:70));
            if(beatSky.getAlpha()!=alpha)beatSky.setAlpha(alpha);
            ui.postDelayed(this,listInMotion?100:40);
        }
    };
    void refreshPlayerBackground(){if(root==null)return;updateSystemBars();boolean active=visualPage;if(glowActive==active&&glowColor==themedAccent)return;glowActive=active;glowColor=themedAccent;if(!active){
            if(fullNav!=null)fullNav.setBackground(glassSurface(22));
            if(player!=null)player.setBackground(glassSurface(22));
            GradientDrawable sky=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{blend(INK,themedAccent,lightAppearance?.21f:.27f),INK,blend(INK,palette(0xff697cf5,0xff758bdf),.20f)});
            android.graphics.drawable.Drawable skyLayer=sky;
            if(BuildConfig.FULL){
                beatSky=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{themedAccent,themedAccent&0xffffff,(themedAccent&0xffffff)|0x99000000});
                beatSky.setAlpha(0);
                skyLayer=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{sky,beatSky});
            }
            root.setBackground(snow()?new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{skyLayer,new Frost()}):skyLayer);
            return;
        }final int color=themedAccent;root.setBackground(new android.graphics.drawable.Drawable(){final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);final float[] hsv=new float[3];final android.graphics.RadialGradient[] gradients=new android.graphics.RadialGradient[3];int cachedW=-1,cachedH=-1;int glowIndex=0;int shift(float h){android.graphics.Color.colorToHSV(color,hsv);hsv[0]=(hsv[0]+h+360)%360;hsv[1]=Math.max(.45f,hsv[1]);hsv[2]=.9f;return android.graphics.Color.HSVToColor(hsv);}void glow(android.graphics.Canvas c,android.graphics.Rect b,float x,float y,float r,int col,float intensity){int index=glowIndex++;if(gradients[index]==null)gradients[index]=new android.graphics.RadialGradient(x,y,Math.max(1,r),new int[]{col|0xff000000,(col&0xffffff)|0x5a000000,col&0xffffff},new float[]{0,.42f,1},android.graphics.Shader.TileMode.CLAMP);paint.setShader(gradients[index]);paint.setColor(android.graphics.Color.WHITE);paint.setAlpha(Math.max(0,Math.min(255,(int)(intensity*255))));c.drawRect(b,paint);paint.setShader(null);paint.setAlpha(255);}public void draw(android.graphics.Canvas c){android.graphics.Rect b=getBounds();if(b.width()!=cachedW||b.height()!=cachedH){cachedW=b.width();cachedH=b.height();java.util.Arrays.fill(gradients,null);}glowIndex=0;float w=b.width(),h=b.height(),d=Math.max(w,h),bass=spectrum==null?0:spectrum.lightPulse(),mid=spectrum==null?0:spectrum.lightMid(),high=spectrum==null?0:spectrum.lightHigh(),t=spectrum==null?0:spectrum.lightPhase();paint.setShader(null);paint.setColor(INK);c.drawRect(b,paint);glow(c,b,b.left+w*.28f,b.top+h*.28f,d*.85f,color,.23f+bass*.40f);glow(c,b,b.left+w*.87f,b.top+h*.48f,d*.80f,shift(48),.13f+bass*.25f+mid*.08f);glow(c,b,b.left+w*.18f,b.top+h*.87f,d*.75f,shift(-45),.12f+bass*.24f);if(spectrum!=null&&!spectrum.calm()&&PlaybackService.playing){for(int i=0;i<26;i++){paint.setColor(shift((i%5-2)*22));paint.setAlpha((int)(255*(.035f+bass*(.05f+(i%4)*.023f))));c.drawCircle(b.left+w*((i*73%101)+.5f)/102,b.top+h*((i*43%97)+.5f)/98,Math.max(.65f,d*(.00065f+(i%3)*.00048f)),paint);}paint.setAlpha(255); }}public void setAlpha(int a){}public void setColorFilter(android.graphics.ColorFilter f){}public int getOpacity(){return android.graphics.PixelFormat.OPAQUE;}});}

    private android.animation.ValueAnimator transition520;
    void applyTrackTheme(int color){
        final int dest=lightAppearance?lightTint(color):color;
        if(transition520!=null)transition520.cancel();
        if(!visible||lib.prefs.getBoolean("reduceMotion",false)||!android.animation.ValueAnimator.areAnimatorsEnabled()||dest==themedAccent){finishTheme(color);return;}
        transition520=android.animation.ValueAnimator.ofArgb(themedAccent,dest);
        transition520.setDuration(430);
        transition520.addUpdateListener(anim->{
            int value=(int)anim.getAnimatedValue();
            if(anim.getAnimatedFraction()>=1f){finishTheme(color);return;}
            themedAccent=value;
            if(mark520!=null)mark520.setColorFilter(value);
            if(seek!=null)seek.setProgressTintList(android.content.res.ColorStateList.valueOf(value));
            if(root.getBackground()!=null)root.getBackground().invalidateSelf();
        });
        transition520.start();
    }
    void finishTheme(int color){themedAccent=lightAppearance?lightTint(color):color;color=themedAccent;tintFull(root,color);updateBadge();if(fullHeader!=null)fullHeader.setBackground(glassSurface(21));refreshPlayerBackground();if(inlineLyric!=null){inlineLyric.setTextColor(lightAppearance?TEXT:Color.WHITE);inlineLyric.setShadowLayer(lightAppearance?0:dp(3),0,dp(1),0x88000000);}if(seek!=null){seek.setProgressTintList(android.content.res.ColorStateList.valueOf(color));seek.setThumbTintList(android.content.res.ColorStateList.valueOf(color));}if(meter!=null)meter.setProgressTintList(android.content.res.ColorStateList.valueOf(color));if(nowPlay!=null){styleTransport(nowPlay);styleTransport(miniPlay);orderStyle();}updateRepeat();updateFullPage();if(adapter!=null)adapter.notifyDataSetChanged();}
    void themeTrack(String id){if(id.isEmpty()){themedColor=INK;applyTrackTheme(MINT);return;}int cached=CoverArt.trackAccent(lib,null,id);themedColor=lightAppearance?blend(Color.WHITE,cached,.15f):Color.rgb(14+Color.red(cached)/6,20+Color.green(cached)/6,27+Color.blue(cached)/6);applyTrackTheme(blend(cached,Color.WHITE,.33f));searchIO.execute(()->{android.graphics.Bitmap b=CoverArt.loadFor(lib,id);int c=CoverArt.trackAccent(lib,b,id);int dark=Color.rgb(14+Color.red(c)/6,20+Color.green(c)/6,27+Color.blue(c)/6);ui.post(()->{if(!closed&&id.equals(PlaybackService.currentId)){themedColor=lightAppearance?blend(Color.WHITE,c,.15f):dark;applyTrackTheme(blend(c,Color.WHITE,.33f));updateSystemBars();}});});}
    boolean localTab(){return tab.equals("all")||tab.equals("local")||tab.equals("saved")||tab.equals("favorites")||tab.equals("recent");}
    void rememberSearch(String q){if(!MusicDiscovery.query(q))return;try{JSONArray prior=new JSONArray(lib.prefs.getString("recentQueries","[]"));JSONArray next=new JSONArray();next.put(q);for(int i=0;i<prior.length()&&next.length()<8;i++)if(!q.equalsIgnoreCase(prior.optString(i)))next.put(prior.optString(i));lib.prefs.edit().putString("recentQueries",next.toString()).apply();recommendations();}catch(Exception ignored){}}
    void oldRecommendations(){if(discovery==null)return;PlaybackService.flushListening();discovery.removeAllViews();try{JSONArray prior=new JSONArray(lib.prefs.getString("recentQueries","[]"));ArrayList<String> favorites=ListeningStats.favoriteArtists(this);String q=favorites.isEmpty()?prior.optString(0,"focus music"):favorites.get(0);weighted(discovery,BuildConfig.FULL?fullButton("Refresh",this::discover,false):btn("For you",this::discover));for(String suggestion:new String[]{q,favorites.size()>1?favorites.get(1):prior.optString(1,"instrumental")}){Button b=BuildConfig.FULL?fullButton(suggestion,()->{search.setText(suggestion);find();},false):btn(suggestion,()->{search.setText(suggestion);find();});b.setSingleLine(true);b.setEllipsize(android.text.TextUtils.TruncateAt.END);weighted(discovery,b);}}catch(Exception ignored){}}
    void toggleVisual(){if(spectrum==null)return;if(BuildConfig.FULL){boolean waiting=waitingForMix==searchGeneration;searchGeneration++;if(waiting)waitingForMix=searchGeneration;loadingMoreResults=false;}visualPage=!visualPage;if(BuildConfig.FULL&&!visualPage)fullStudioExpanded=false;updateVisual();}
    // Only the spectrum can spill outside its slot. ListView recycles a row once
    // its edge leaves this viewport, so its drawing boundary must match exactly.
    private ListView trackViewport(){
        ListView view=new ListView(this){
            @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                super.onSizeChanged(w,h,oldW,oldH);
                setClipBounds(new android.graphics.Rect(0,0,w,h));
            }
        };
        view.setClipChildren(true);
        view.setClipToPadding(true);
        view.setVerticalFadingEdgeEnabled(false);
        return view;
    }
    void updateVisual(){if(visualPage)compactHeader(false,false);boolean changed=visualTransitionPage!=visualPage;visualTransitionPage=visualPage;refreshSavedSelection();if(resultControls!=null)resultControls.setVisibility(!visualPage&&(tab.equals("search")||tab.equals("discover"))&&remote.length()>0?View.VISIBLE:View.GONE);if(spectrum==null)return;root.setClipChildren(!visualPage);root.setClipToPadding(!visualPage);if(!visualPage){readingLyrics=false;spectrum.animate().cancel();spectrum.setTranslationX(0);}if(BuildConfig.FULL)updateFullPage();list.setVisibility(visualPage?View.GONE:View.VISIBLE);spectrum.setVisibility(visualPage&&!readingLyrics?View.VISIBLE:View.GONE);if(visualPage&&!readingLyrics&&visible&&!isInPictureInPictureMode())spectrum.start();else spectrum.stop();syncBeat();if(BuildConfig.FULL)updateFullPage();if(BuildConfig.FULL&&changed&&!visualPage)refreshTransfers();if(changed&&BuildConfig.FULL&&root!=null){root.animate().cancel();root.setTranslationY(0);root.setAlpha(1);if(!lib.prefs.getBoolean("reduceMotion",false)&&android.animation.ValueAnimator.areAnimatorsEnabled()&&!isInPictureInPictureMode()){root.setAlpha(.55f);root.animate().alpha(1).setDuration(230).start();}}}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==57){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)bluetoothSetup();else note("Bluetooth permission denied");}if(request==56){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)directDialog();else note("Wi-Fi Direct permission denied");}if(request==53){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)scanDeviceMusic();else note("Music permission denied");}}
    void miniPlayer(){if(!BuildConfig.FULL)return;if(!getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)){note("This phone does not support picture-in-picture. Use the playback notification.");return;}if(PlaybackService.currentId.isEmpty()){note("Play a track first");return;}try{visualPage=true;updateVisual();enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(16,9)).build());}catch(Exception e){error(e);}}
    @Override public void onPictureInPictureModeChanged(boolean pip,android.content.res.Configuration config){super.onPictureInPictureModeChanged(pip,config);if(spectrum==null)return;if(BuildConfig.FULL){visualPage=true;updateVisual();return;}for(int i=0;i<root.getChildCount();i++){View v=root.getChildAt(i);if(v!=spectrum)v.setVisibility(pip?View.GONE:View.VISIBLE);}if(!pip){transferMeter.setVisibility(SyncService.running?View.VISIBLE:View.GONE);visualPage=true;updateVisual();}else {spectrum.setVisibility(View.VISIBLE);spectrum.stop();}}
    @Override protected void onResume(){super.onResume();visible=true;if(releaseUpdates!=null)releaseUpdates.resume();fullArtId="";Library.invalidateStorage();render();updateVisual();ui.removeCallbacks(tick);ui.post(tick);ui.removeCallbacks(lyricTick);ui.post(lyricTick);if(BuildConfig.FULL){refreshDeviceMusic();}if(!busy&&!SyncService.running)scanInbox(false);watchInbox();startNearby();}
    @Override protected void onPause(){StudioDialog.stopActive();visible=false;syncBeat();if(releaseUpdates!=null)releaseUpdates.pause();ui.removeCallbacks(inboxWatch);stopNearby();if(spectrum!=null)spectrum.stop();ui.removeCallbacks(tick);ui.removeCallbacks(lyricTick);hideInlineLyrics();super.onPause();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level>=TRIM_MEMORY_RUNNING_CRITICAL&&!visible&&!tab.equals("saved")&&!BuildConfig.FULL){remote=new JSONArray();tab="saved";adapter.rows.clear();adapter.notifyDataSetChanged();}}
    private ImageView mark520;
    private android.graphics.Bitmap photo520;
    private Button scopeButton,view520;
    private LinearLayout unifiedBar;
    private String lastScope520="";
    private float downRawX,downRawY;
    private boolean opening,closing;
    private boolean motionAllowed(){return !lib.prefs.getBoolean("reduceMotion",false)&&android.animation.ValueAnimator.areAnimatorsEnabled();}
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(!BuildConfig.FULL||player==null||spectrum==null||isInPictureInPictureMode())return super.dispatchTouchEvent(event);
        float x=event.getRawX(),y=event.getRawY();
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
            downRawX=x;downRawY=y;int[] pos=new int[2];player.getLocationOnScreen(pos);
            opening=!collapsed&&!visualPage&&y>=pos[1]&&!PlaybackService.currentId.isEmpty();
            closing=visualPage&&y<pos[1]&&(!readingLyrics||verses==null||!verses.canScrollVertically(-1));
        }else if(event.getActionMasked()==MotionEvent.ACTION_CANCEL||event.getPointerCount()>1)opening=closing=false;
        else if(event.getActionMasked()==MotionEvent.ACTION_UP&&(opening||closing)){
            float dy=y-downRawY;
            if(!dragging&&Math.abs(dy)>dp(60)&&Math.abs(dy)>1.55f*Math.abs(x-downRawX)&&((opening&&dy<0&&!visualPage)||(closing&&dy>0&&visualPage))){
                MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();
                opening=closing=false;toggleVisual();if(motionAllowed()){root.setTranslationY(dy>0?-dp(28):dp(36));root.animate().translationY(0).setDuration(220).start();}return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }
    void installSwipes(){
        spectrum.setContentDescription("Tap for lyrics. Swipe sideways to change songs or down to close.");
        spectrum.setOnTouchListener(new View.OnTouchListener(){
            float x,y;
            public boolean onTouch(View v,MotionEvent e){
                float dx=e.getRawX()-x,dy=e.getRawY()-y;
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        if(PlaybackService.currentId.isEmpty()||!spectrum.onDisc(e.getX(),e.getY()))return false;
                        x=e.getRawX();y=e.getRawY();v.animate().cancel();return true;
                    case MotionEvent.ACTION_MOVE:
                        if(motionAllowed())v.setTranslationX(Math.abs(dx)>Math.abs(dy)*1.4f&&PlaybackService.hasNeighbour(dx<0?1:-1)?dx*.72f:0);return true;
                    case MotionEvent.ACTION_UP:
                        if(Math.abs(dx)>dp(35)&&Math.abs(dx)>1.4*Math.abs(dy)){
                            int dir=dx<0?1:-1;if(!PlaybackService.hasNeighbour(dir)){v.setTranslationX(0);return true;}
                            if(!motionAllowed()){command(dir>0?"next":"previous",0);return true;}
                            String original=PlaybackService.currentId;
                            command(dir>0?"next":"previous",0);
                            v.animate().translationX(-dir*v.getWidth()*.72f).setDuration(75).withEndAction(()->{
                                if(closed||!visualPage||original.equals(PlaybackService.currentId)){v.setTranslationX(0);return;}
                                v.setTranslationX(dir*v.getWidth()*.52f);v.animate().translationX(0).setDuration(145).start();
                            }).start();return true;
                        }
                        if(Math.hypot(dx,dy)<dp(14))v.performClick();
                    case MotionEvent.ACTION_CANCEL:v.animate().translationX(0).setDuration(135).start();return true;
                    default:return true;
                }
            }
        });
        spectrum.setOnClickListener(v->{if(BuildConfig.FULL)readLyrics(true);else lyricsDialog();});
    }
    void loadPortrait(){
        File file=new File(getFilesDir(),"portrait.jpg");if(!file.exists())return;
        indexWorker.execute(()->{android.graphics.Bitmap b=android.graphics.BitmapFactory.decodeFile(file.getPath());ui.post(()->{if(!closed){photo520=b;updateBadge();syncPortrait();}});});
    }
    void savePortrait(Uri uri){
        indexWorker.execute(()->{
            try{
                android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){android.graphics.BitmapFactory.decodeStream(in,null,opts);}
                if(opts.outWidth<=0||opts.outHeight<=0)throw new IOException();
                opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>768)opts.inSampleSize*=2;
                opts.inJustDecodeBounds=false;android.graphics.Bitmap b;
                try(InputStream in=getContentResolver().openInputStream(uri)){b=android.graphics.BitmapFactory.decodeStream(in,null,opts);}
                if(b==null)throw new IOException();
                ui.post(()->framePortrait(b));
            }catch(Exception err){ui.post(()->note("Choose another picture"));}
        });
    }
    void searchScope(){
        String[] tabs={"discover","all","saved","local","favorites","recent","catalog"};
        new RelayDialog(this).setTitle("Search in").setItems(new String[]{"Online music","Your library","Downloads","Local music","Favourites","History","Open music catalog"},(d,i)->{
            String term=search.getText().toString();if(i==6){catalogDialog();return;}
            if(i==0){showFullDiscover();search.setText(term);if(!term.isEmpty())find();}
            else{groupField=groupValue="";librarySearch.setText(term);showFullLibrary(tabs[i]);}
        }).show();
    }
    void switchTiles(){
        boolean grid=!lib.prefs.getBoolean("tile520",false);lib.prefs.edit().putBoolean("tile520",grid).apply();
        if(view520!=null)view520.setText(grid?"☰":"▦");if(adapter!=null){adapter.notifyDataSetChanged();list.setSelection(0);}
    }
    View tileStrip(int position,int count,View recycled){
        LinearLayout strip=recycled instanceof LinearLayout?(LinearLayout)recycled:row();
        if(strip.getChildCount()!=count){
            strip.removeAllViews();
            int side=Math.max(60,(getResources().getConfiguration().screenWidthDp-32)/count-22);
            for(int i=0;i<count;i++){
                LinearLayout card=col();inset(card,8);
                ImageView art=new ImageView(this);art.setScaleType(ImageView.ScaleType.CENTER_CROP);
                art.setBackground(fullShape(SURFACE,12));art.setClipToOutline(true);card.addView(art,new LinearLayout.LayoutParams(-1,dp(side)));
                TextView title=heading("",14),artist=text("",12,SLATE);
                for(TextView line:new TextView[]{title,artist}){line.setSingleLine();line.setEllipsize(android.text.TextUtils.TruncateAt.END);card.addView(line);}
                title.setPadding(0,dp(8),0,dp(3));
                Button more=fullButton("•••",()->{},false);card.addView(more,new LinearLayout.LayoutParams(-1,dp(38)));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.setMargins(dp(3),0,dp(3),0);strip.addView(card,lp);
            }
        }
        for(int i=0;i<count;i++){
            int at=position*count+i;LinearLayout card=(LinearLayout)strip.getChildAt(i);
            card.setVisibility(at>=adapter.rows.size()?View.INVISIBLE:View.VISIBLE);if(at>=adapter.rows.size())continue;
            JSONObject item=adapter.rows.get(at);String video=videoId(item),id=video.isEmpty()?item.optString("id"):"yt-"+video;
            boolean active=id.equals(PlaybackService.currentId);
            covers.bindRow((ImageView)card.getChildAt(0),id);TextView title=(TextView)card.getChildAt(1);
            title.setText(item.optString("title"));title.setTextColor(active?themedAccent:TEXT);
            ((TextView)card.getChildAt(2)).setText(item.optString("artist","Unknown artist"));
            long appearance=((long)themedAccent<<1)|(active?1:0);
            if(!(card.getTag() instanceof Long)||((Long)card.getTag()).longValue()!=appearance){
                card.setBackground(glass(18,true,active));card.setTag(appearance);
            }
            card.setOnClickListener(v->{if(active)command("toggle",0);else if(indexed(id))start(id);else playOnline(item,false);});
            View more=card.getChildAt(3);more.setContentDescription("Actions for "+item.optString("title"));
            more.setOnClickListener(v->{if(indexed(id))savedTrackMore(id);else adapter.rowView(at,null,strip).findViewWithTag("gridOptions").performClick();});
            card.setOnLongClickListener(v->{more.performClick();return true;});
        }
        return strip;
    }
    boolean safeMusic520(JSONObject t){
        String title=t.optString("title");
        if(!MusicDiscovery.query(title))return false;
        if(videoId(t).isEmpty()&&!t.optString("id").startsWith("yt-")&&indexed(t.optString("id")))return true;
        return musicCandidate(t)&&(t.optBoolean("musicTrack")||!t.optString("musicCategory").isEmpty()||
            t.optString("artist").toLowerCase(Locale.ROOT).endsWith(" - topic")||musicSignal.matcher(title).find());
    }
    private static final java.util.regex.Pattern musicSignal=java.util.regex.Pattern.compile("\\b(official (audio|music video)|lyrics?|remix|nightcore|instrumental|soundtrack|phonk|sped up|slowed|mashup|lo-?fi|music mix|dj set|visuali[sz]er)\\b",2);
    void recommendations(){
        if(discovery==null)return;if(!BuildConfig.FULL){oldRecommendations();return;}
        if(discovery.getChildCount()>0)return;
        weighted(discovery,fullButton("Mixes ▾",this::mixPage,false));weighted(discovery,fullButton("Refresh",this::discover,false));
        Button dice=fullButton("⚄",this::rollMix,false);dice.setTextSize(22);dice.setContentDescription("Play a random recommendation");discovery.addView(dice,new LinearLayout.LayoutParams(dp(46),dp(46)));
        discovery.addView(view520,new LinearLayout.LayoutParams(dp(46),dp(46)));
        for(int k=0;k<2;k++){Button b=(Button)discovery.getChildAt(k);b.setPadding(dp(2),0,dp(2),0);b.setSingleLine(true);b.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
    }
    void rollMix(){
        ArrayList<JSONObject> choices=new ArrayList<>();
        for(JSONObject t:adapter.rows)if(safeMusic520(t)&&!t.optString("id").equals(PlaybackService.currentId)&&!("yt-"+videoId(t)).equals(PlaybackService.currentId))choices.add(t);
        if(choices.isEmpty()){note("Choose a mix with music first");return;}
        JSONObject t=choices.get(new Random().nextInt(choices.size()));String vid=videoId(t),id=vid.isEmpty()?t.optString("id"):"yt-"+vid;
        if(indexed(id))start(id);else playOnline(t,false);
    }
    void mixPage(){
        String[] names={"For you","Forgotten favourites","On repeat","Library shuffle","History"};
        new RelayDialog(this).setTitle("Listen again").setItems(names,(dialog,i)->{
            if(i==0){discover();return;}if(i==4){showFullLibrary("recent");return;}
            int ticket=++searchGeneration;
            indexWorker.execute(()->{
                try{
                    JSONObject meta=lib.metadata();ArrayList<String> ids=new ArrayList<>();
                    if(i==1)ids.addAll(forgotten(meta,new ListeningStats(this).tracks));
                    else if(i==2)ids.addAll(ListeningStats.mostPlayedIds(this));
                    else{for(JSONObject song:lib.saved())ids.add(song.optString("id"));Collections.shuffle(ids);}
                    JSONArray songs=new JSONArray();
                    for(String id:ids){JSONObject t=meta.optJSONObject(id);if(t!=null)songs.put(new JSONObject(t.toString()).put("id",id));if(songs.length()>=60)break;}
                    ui.post(()->{if(closed||ticket!=searchGeneration)return;tab="discover";fullView="discover";resultPage=0;remote=songs;render();discoveryLabel.setText(names[i]);note(adapter.rows.isEmpty()?"No matching songs yet":names[i]+" · "+adapter.rows.size()+" songs");});
                }catch(Exception e){ui.post(()->error(e));}
            });
        }).show();
    }
    ArrayList<String> queueIds(){
        ArrayList<String> q=PlaybackService.queue520();String current=PlaybackService.currentId;
        if(!current.isEmpty()&&!q.contains(current))q.add(0,current);return q;
    }
    void queueStream(JSONObject row,boolean next){
        if(!lib.prefs.getBoolean("onlineConsent",false)){
            new RelayDialog(this).setTitle("Stream queued audio?").setMessage("Relay will contact YouTube when this track comes up. This uses mobile data when Wi-Fi is unavailable.")
                .setNegativeButton("Cancel",null).setPositiveButton("Allow streaming",(d,i)->{
                    lib.prefs.edit().putBoolean("onlineConsent",true).apply();queueStream(row,next);
                }).show();return;
        }
        String video=videoId(row);if(video.isEmpty())return;
        lib.rememberRemote(row,video,false);
        String id="yt-"+video;
        if(PlaybackService.currentId.isEmpty()){startStandalone(row);return;}
        enqueue520(id,next);
    }
    boolean canQueueStream(String id){
        return BuildConfig.FULL&&id.matches("yt-[A-Za-z0-9_-]{11}")&&lib.prefs.getBoolean("onlineConsent",false)&&lib.get(id).has("youtubeId");
    }
    void enqueue520(String id,boolean next){
        String current=PlaybackService.currentId;if(current.isEmpty()){start(id);return;}if(current.equals(id)){note("Already playing");return;}
        ArrayList<String> q=queueIds();q.remove(id);q.add(next?q.indexOf(current)+1:q.size(),id);
        PlaybackService.setQueue520(q);note(next?"Playing next":"Added to queue");
    }
    void playDeck(ArrayList<String> q,String id){
        if(id==null)return;
        if(!indexed(id)){
            if(canQueueStream(id))startStandalone(lib.get(id),q);else note("Song unavailable");
            return;
        }
        onlineGeneration++;startForegroundService(new Intent(this,PlaybackService.class).setAction("play").putExtra("id",id).putStringArrayListExtra("queue",q));
    }
    void shuffleUpcoming(){
        ArrayList<String> q=queueIds();int index=q.indexOf(PlaybackService.currentId)+1;
        if(index==q.size())for(JSONObject item:adapter.rows){String id=item.optString("id");if(indexed(id)&&!q.contains(id))q.add(id);}
        if(q.size()<=index){note("Choose a saved song first");return;}
        String before=q.get(index);Collections.shuffle(q.subList(index,q.size()));
        if(index+1<q.size()&&before.equals(q.get(index)))Collections.swap(q,index,index+1);
        if(PlaybackService.currentId.isEmpty())playDeck(q,q.get(0));else{PlaybackService.setQueue520(q);note("Shuffled upcoming songs");}
    }
    private class QueueRow extends LinearLayout {
        final ImageView art=new ImageView(MainActivity.this);
        final TextView name=heading("",15),detail=text("",12,SLATE);
        QueueRow(){
            super(MainActivity.this);setGravity(Gravity.CENTER_VERTICAL);setBackground(glassSurface(16));inset(this,10);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);art.setBackground(fullShape(PANEL,10));art.setClipToOutline(true);
            addView(art,new LinearLayout.LayoutParams(dp(48),dp(48)));LinearLayout words=col();words.setPadding(dp(12),0,dp(6),0);
            name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);detail.setSingleLine(true);detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(name);words.addView(detail);weighted(this,words);addView(text("•••",13,themedAccent));
        }
        void showTrack(String key,int order){
            JSONObject t=lib.get(key);name.setText(t.optString("title",key));detail.setText((order==0?"Playing":order+"  ·  "+t.optString("artist","Unknown artist")));
            covers.bind(art,key);
        }
    }
    void nextPage(){
        ArrayList<String> q=queueIds();String id=PlaybackService.currentId;int first=q.indexOf(id)+1;
        
        
        LinearLayout box=col();inset(box,12);
        if(!id.isEmpty()){QueueRow current=new QueueRow();current.showTrack(id,0);current.getChildAt(2).setVisibility(View.GONE);box.addView(current);gap(box,8);}
        ListView rows=new ListView(this);rows.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));rows.setDividerHeight(dp(6));
        rows.setAdapter(new BaseAdapter(){
            public int getCount(){return q.size()-first;}public Object getItem(int i){return q.get(first+i);}
            public long getItemId(int i){return first+i;}
            public View getView(int i,View old,ViewGroup parent){QueueRow r=old instanceof QueueRow?(QueueRow)old:new QueueRow();r.showTrack(q.get(first+i),i+1);return r;}
        });
        if(q.size()>first)box.addView(rows,new LinearLayout.LayoutParams(-1,dp(Math.min(410,Math.max(96,getResources().getConfiguration().screenHeightDp-350))),1));
        else box.addView(text("Choose Play next or Add to queue on a song.",14,SLATE));
        gap(box,6);HorizontalScrollView options=new HorizontalScrollView(this);LinearLayout tools=row();options.addView(tools);box.addView(options);
        AlertDialog sheet=new RelayDialog(this).setTitle("Up next · "+(q.size()-first)).setView(box).setPositiveButton("Done",null).show();
        android.content.DialogInterface.OnClickListener select=(d,i)->{
            sheet.dismiss();
            if(!q.equals(queueIds())||!id.equals(PlaybackService.currentId)){nextPage();return;}
            if(i==0){shuffleUpcoming();nextPage();return;}
            if(i==1){q.subList(first,q.size()).clear();PlaybackService.setQueue520(q);return;}
            if(i==2||i==3){deckSlot(i==2,new ArrayList<>(q.subList(first,q.size())));return;}
            int at=first+i-4;String chosen=q.get(at);
            new RelayDialog(this).setTitle(lib.get(chosen).optString("title",chosen)).setItems(new String[]{"Play now","Play next","Move up","Move down","Remove from queue"},(dd,j)->{
                if(!q.equals(queueIds())||!id.equals(PlaybackService.currentId)){nextPage();return;}
                if(j==0){playDeck(q,chosen);return;}
                q.remove(at);if(j!=4)q.add(j==1?first:Math.max(first,Math.min(q.size(),at+(j==2?-1:1))),chosen);
                PlaybackService.setQueue520(q);nextPage();
            }).show();
        };
        rows.setOnItemClickListener((p,v,i,k)->select.onClick(sheet,i+4));
        String[] toolNames={"Shuffle","Clear","Save","Load"};
        for(int k=0;k<4;k++){int i=k;tools.addView(fullButton(toolNames[k],()->select.onClick(sheet,i),false));}
    }
    void deckSlot(boolean save,ArrayList<String> songs){
        String[] names={"Queue A","Queue B","Queue C"};
        new RelayDialog(this).setTitle(save?"Save upcoming songs":"Load saved songs").setItems(names,(d,i)->{
            if(save){lib.prefs.edit().putString("q520:"+i,new JSONArray(songs).toString()).apply();note("Saved "+names[i]);return;}
            try{
                JSONArray data=new JSONArray(lib.prefs.getString("q520:"+i,"[]"));ArrayList<String> q=new ArrayList<>();
                String current=PlaybackService.currentId;
                for(int k=0;k<data.length();k++){String id=data.optString(k);if((indexed(id)||canQueueStream(id))&&!id.equals(current))q.add(id);}
                if(q.isEmpty()){note("No available tracks here");return;}
                if(current.isEmpty())playDeck(q,q.get(0));else{q.add(0,current);PlaybackService.setQueue520(q);nextPage();}
            }catch(Exception e){error(e);}
        }).show();
    }

    @Override protected void onDestroy(){if(transition520!=null)transition520.cancel();if(releaseUpdates!=null)releaseUpdates.close();stopNearby();if(directOwned)stopDirect();closed=true;indexWorker.shutdownNow();visible=false;if(spectrum!=null)spectrum.dispose();if(covers!=null)covers.close();waitingDownloads.clear();ui.removeCallbacksAndMessages(null);poll.shutdownNow();queryIO.shutdownNow();searchIO.shutdownNow();captionIO.shutdownNow();speechIO.shutdownNow();playbackIO.shutdownNow();super.onDestroy();}
}
