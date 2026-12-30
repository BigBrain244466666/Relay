package com.relaymusic.player;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

final class ReleaseUpdates {
    static final String CURRENT="5.21.2", REPO="https://github.com/BigBrain244466666/Relay/releases/download/", API="https://api.github.com/repos/BigBrain244466666/Relay/releases?per_page=100";
    static volatile boolean foreground;
    static final long MAX=512L*1024*1024;
    final Activity a; final Button badge; final android.content.SharedPreferences prefs; final Handler ui=new Handler(Looper.getMainLooper());
    final ExecutorService worker=Executors.newSingleThreadExecutor(); volatile boolean visible,closed; boolean busy,checking; long last; Release found; AlertDialog dialog;
    static class Release {String version,notes,url,digest;long size; Release(String v,String n,String u,String d,long s){version=v;notes=n;url=u;digest=d;size=s;}}
    ReleaseUpdates(Activity a,Button b){this.a=a;ReleaseCheckJob.schedule(a);badge=b;prefs=a.getSharedPreferences("release-updates",0);InstallJournal.reconcile(a);badge.setOnClickListener(v->show());badge.setVisibility(View.GONE);}
    final Runnable poll=this::pollForUpdate;
    private void pollForUpdate(){
        check();
        if(!checking&&!busy&&found!=null&&prefs.getBoolean("automatic",false)&&!prefs.getString("deferred","").equals(found.version))offer();
        schedule();
    }
    void schedule(){ui.removeCallbacks(poll);if(visible&&!closed)ui.postDelayed(poll,60000);}
    void resume(){visible=true;foreground=true;((NotificationManager)a.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(ReleaseCheckJob.NOTIFICATION);check();schedule();if(found!=null&&!prefs.getString("deferred","").equals(found.version)&&!busy)offer();}
    void pause(){visible=false;foreground=false;ui.removeCallbacks(poll);}
    void close(){closed=true;pause();worker.shutdownNow();if(dialog!=null)dialog.dismiss();}
    static HttpURLConnection connect(String u) throws Exception {HttpURLConnection c=(HttpURLConnection)new URL(u).openConnection();c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestProperty("User-Agent","RelayMusic/"+CURRENT);if(c.getResponseCode()!=200){int code=c.getResponseCode();c.disconnect();throw new IOException("Release server HTTP "+code);}return c;}
    static String read(InputStream in,int max)throws IOException {ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[8192];for(int n;(n=in.read(b))!=-1;){if(o.size()+n>max)throw new IOException("Release response too large");o.write(b,0,n);}return o.toString("UTF-8");}
    static Release select(JSONArray releases, boolean complete) {Release best=null;Map<String,String> history=new LinkedHashMap<>();for(int i=0;i<releases.length();i++){JSONObject r=releases.optJSONObject(i);if(r==null||r.optBoolean("draft"))continue;String tag=r.optString("tag_name"),v=tag.replaceFirst("^v","");history.putIfAbsent(tag,r.isNull("body")?null:r.optString("body"));if(ReleaseVersion.compare(v,CURRENT)<=0||best!=null&&ReleaseVersion.compare(v,best.version)<=0)continue;String name="Relay-Android-"+(BuildConfig.FULL?"Full":"Lite")+"-"+v+".apk";JSONArray assets=r.optJSONArray("assets");if(assets==null)continue;for(int j=0;j<assets.length();j++){JSONObject item=assets.optJSONObject(j);if(item==null)continue;String d=item.optString("digest"),u=item.optString("browser_download_url");long size=item.optLong("size");if(name.equals(item.optString("name"))&&"uploaded".equals(item.optString("state"))&&u.equals(REPO+tag+"/"+name)&&d.matches("sha256:[0-9a-fA-F]{64}")&&size>0&&size<=MAX){best=new Release(v,"",u,d.substring(7).toLowerCase(Locale.ROOT),size);break;}}}if(best!=null)best.notes=ReleaseVersion.combinedNotes(history,CURRENT,best.version,complete);return best;}
    static Release fetchRelease() throws Exception {JSONArray all=new JSONArray();for(int page=1;page<=10;page++){HttpURLConnection c=connect(API+"&page="+page);JSONArray batch;try(InputStream in=c.getInputStream()){batch=new JSONArray(read(in,4*1024*1024));}finally{c.disconnect();}for(int i=0;i<batch.length();i++)all.put(batch.get(i));if(batch.length()<100)return select(all,true);}return select(all,false);}
    void check(){check(false);}
    void check(boolean manual){
        if(closed)return;
        if(busy||checking){if(manual)android.widget.Toast.makeText(a,busy?"Update in progress":"Already checking for updates",android.widget.Toast.LENGTH_SHORT).show();return;}
        if(!CoverArt.connected(a)){if(manual)message("Connect to the internet to check for updates.");return;}
        if(!manual&&last!=0&&SystemClock.elapsedRealtime()-last<600000)return;
        last=SystemClock.elapsedRealtime();checking=true;
        if(manual)android.widget.Toast.makeText(a,"Checking for updates…",android.widget.Toast.LENGTH_SHORT).show();
        worker.execute(()->{try{Release r=fetchRelease();ui.post(()->{if(closed)return;found=r;badge.setVisibility(r==null?View.GONE:View.VISIBLE);if(r!=null){badge.setText("↑");badge.setContentDescription("Update to Relay "+r.version);if(visible&&(manual||!prefs.getString("deferred","").equals(r.version))){if(manual)show();else offer();}}else if(manual&&visible)new RelayDialog(a).setTitle("You're up to date").setMessage("Relay "+CURRENT).setPositiveButton("OK",null).show();});}catch(Exception e){ui.post(()->{if(manual&&!closed)message(e.getMessage());});}finally{ui.post(()->checking=false);}});
    }
    static CharSequence formattedNotes(String raw){
        android.text.SpannableStringBuilder out=new android.text.SpannableStringBuilder();
        for(String original:raw.split("\\r?\\n")){
            String line=original.trim();if(line.isEmpty())continue;
            if(line.matches("(?i)(\\*\\*Full Changelog\\*\\*|Full Changelog)\\s*:.*"))continue;
            boolean version=line.matches("v[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}");
            boolean heading=line.matches("#{1,6}\\s+.*");
            boolean bullet=line.matches("([-*+]\\s+|[0-9]+\\.\\s+).*");
            line=line.replaceFirst("^#{1,6}\\s+","").replaceFirst("^([-*+]\\s+|[0-9]+\\.\\s+)","• ").replaceAll("\\[([^\\]]+)\\]\\(https?://[^)]+\\)","$1").replaceAll("\\*\\*([^*]+)\\*\\*","$1").replaceAll("`([^`]+)`","$1");
            if(out.length()>0)out.append(version||heading?"\n\n":"\n");int start=out.length();out.append(line);
            if(version||heading){out.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),start,out.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);out.setSpan(new android.text.style.RelativeSizeSpan(heading?1.12f:.94f),start,out.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
        }
        return out;
    }
    void offer(){
        if(closed||!visible||busy||dialog!=null&&dialog.isShowing())return;
        if(!prefs.getBoolean("automatic",false)||Build.VERSION.SDK_INT<31||UpdatePolicy.legacy(Build.MANUFACTURER,Build.VERSION.SDK_INT)
            ||InstallJournal.interrupted(a)||!a.getPackageManager().canRequestPackageInstalls()
            ||!LibraryBackup.ready(new Library(a))||a.getPackageName().contains(".preview")){show();return;}
        if(visible&&found!=null&&!busy&&a instanceof MainActivity&&((MainActivity)a).canAutoUpdate())install(found,false);
    }
    void show(){if(!visible||closed||busy||found==null||dialog!=null&&dialog.isShowing())return;Release r=found;android.widget.LinearLayout body=ListeningDashboard.col(a);body.setPadding(ListeningDashboard.dp(a,16),0,ListeningDashboard.dp(a,16),ListeningDashboard.dp(a,12));android.widget.TextView headline=ListeningDashboard.text(a,"Relay Music  "+r.version,25,ListeningDashboard.accent(a));ListeningDashboard.card(a,headline,0xff242c38);body.addView(headline);body.addView(ListeningDashboard.text(a,CURRENT+" → "+r.version+String.format(Locale.ROOT," · %.1f MB",r.size/1e6),14,0xffaab8c8));body.addView(ListeningDashboard.text(a,"What’s new",18,0xffedf1f7));android.widget.TextView notes=ListeningDashboard.text(a,"",14,0xffedf1f7);notes.setText(formattedNotes(r.notes));body.addView(notes);body.addView(ListeningDashboard.text(a,"Back up saved music before installing.",13,0xffaab8c8));android.widget.ScrollView scroll=new android.widget.ScrollView(a);scroll.addView(body);dialog=new RelayDialog(a).setTitle("Software update").setView(scroll).setNegativeButton("Later",(d,w)->defer(r)).setPositiveButton("Update",(d,w)->chooseInstall(r)).show();dialog.setOnCancelListener(d->defer(r));dialog.setCanceledOnTouchOutside(true);}
    void defer(Release r){prefs.edit().putString("deferred",r.version).apply();}
    void chooseInstall(Release r){
        boolean legacy=UpdatePolicy.legacy(Build.MANUFACTURER,Build.VERSION.SDK_INT);
        if(legacy)new RelayDialog(a).setTitle("Update compatibility").setMessage("Use the browser download on older devices. Keep Relay installed. A full phone reboot is not expected; do not retry if it happens again.").setPositiveButton("Browser download",(d,w)->install(r,true)).setNegativeButton("Later",null).show();
        else new RelayDialog(a).setTitle("Install update").setMessage("Relay will stop playback and protect your saved music before installation.").setPositiveButton("Install",(d,w)->install(r,false)).setNeutralButton("Browser download",(d,w)->install(r,true)).setNegativeButton("Later",null).show();
    }
    void install(Release r,boolean browser){if(busy||closed)return;defer(r);Library lib=new Library(a);
        if(a instanceof MainActivity && !((MainActivity)a).prepareForUpdate()){message("Finish music transfers before updating.");return;}
        if(!LibraryBackup.ready(lib)){new RelayDialog(a).setTitle("Protect your music").setMessage("Save a current music backup outside Relay before updating. After saving it, tap the update arrow again.").setPositiveButton("Back up",(d,w)->{if(a instanceof MainActivity)((MainActivity)a).chooseLibraryBackup();}).setNegativeButton("Later",null).show();return;}
        if(!browser&&!a.getPackageManager().canRequestPackageInstalls()){new RelayDialog(a).setTitle("Allow app updates").setMessage("Allow Relay to install updates, then return and tap the update badge.").setPositiveButton("Settings",(d,w)->a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())))).setNeutralButton("Browser download",(d,w)->install(r,true)).setNegativeButton("Later",null).show();return;}
        busy=true;badge.setText("0%");worker.execute(()->{File file=UpdateFileProvider.file(a),part=new File(file.getParentFile(),"download.tmp.apk");try{
            InstallJournal.write(a,r.version,"checking backup");lib.checkpoint();LibraryBackup.verifyCurrent(lib);
            if(a.getCacheDir().getUsableSpace()<UpdatePolicy.requiredBytes(r.size))throw new IOException("Not enough free storage for safe installation. Free space before updating.");
            if(browser){InstallJournal.write(a,r.version,"browser handoff");ui.post(()->{busy=false;if(closed||!visible)return;badge.setText("↑");try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(r.url)));}catch(Exception e){message("Open the official GitHub release in your browser.");}});return;}
            InstallJournal.write(a,r.version,"downloading");file.getParentFile().mkdirs();MessageDigest sha=MessageDigest.getInstance("SHA-256");long n=0;
            if(file.isFile()&&file.length()==r.size){try(InputStream cached=new FileInputStream(file)){byte[] b=new byte[65536];for(int len;(len=cached.read(b))!=-1;){sha.update(b,0,len);n+=len;}}if(!hexDigest(sha).equals(r.digest))n=0;}
            sha.reset();if(n==r.size){try(InputStream cached=new FileInputStream(file);FileOutputStream out=new FileOutputStream(part)){byte[] b=new byte[65536];for(int len;(len=cached.read(b))!=-1;){sha.update(b,0,len);out.write(b,0,len);}out.getFD().sync();}}else{n=0;HttpURLConnection c=connect(r.url);
            try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(part)){byte[] b=new byte[65536];for(int len;(len=in.read(b))!=-1;){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Update interrupted");n+=len;if(n>r.size||n>MAX)throw new IOException("Unexpected update size");sha.update(b,0,len);out.write(b,0,len);if(n%524288<len){final int percent=(int)(100*n/r.size);ui.post(()->{if(!closed)badge.setText(percent+"%");});}}out.getFD().sync();}finally{c.disconnect();}}
            StringBuilder hex=new StringBuilder();for(byte b:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));if(n!=r.size||!hex.toString().equals(r.digest))throw new IOException("Update checksum mismatch");
            InstallJournal.write(a,r.version,"verifying APK");PackageManager pm=a.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;PackageInfo old=pm.getPackageInfo(a.getPackageName(),flags),next=pm.getPackageArchiveInfo(part.getAbsolutePath(),flags);if(next==null)throw new IOException("Cannot read APK package metadata. Use browser download without uninstalling.");String identityError=UpdateIdentity.error(a.getPackageName(),next.packageName,(Build.VERSION.SDK_INT>=28?old.getLongVersionCode():old.versionCode),(Build.VERSION.SDK_INT>=28?next.getLongVersionCode():next.versionCode),signers(old),signers(next));if(identityError!=null)throw new IOException(identityError+". Existing installation unchanged.");
            if(!part.renameTo(file))throw new IOException("Cannot retain verified update APK");
            lib.checkpoint();LibraryBackup.verifyCurrent(lib);if(!visible||closed)throw new IOException("Open Relay to continue updating");if(!LibraryBackup.ready(lib))throw new IOException("Library changed. Back up before updating.");
            if(prefs.getBoolean("automatic",false)&&!PlaybackService.currentId.isEmpty())throw new IOException("Playback resumed. Retry when idle.");
            ui.post(()->{busy=false;if(closed)return;badge.setText("↑");if(!visible){message("Open Relay to install the downloaded update.");return;}try{if(!a.getPackageManager().canRequestPackageInstalls())throw new IOException("Allow Relay to install unknown apps first.");InstallJournal.write(a,r.version,"installer opened");Uri uri=Uri.parse("content://"+a.getPackageName()+".updates/update.apk");Intent intent=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri("Relay update",uri));a.startActivity(intent);}catch(Exception e){InstallJournal.write(a,r.version,"installer unavailable");new RelayDialog(a).setTitle("Installation unavailable").setMessage("The verified APK is saved. Retry or install through your browser.").setPositiveButton("Browser download",(d,w)->install(r,true)).setNegativeButton("Later",null).show();}});
        }catch(Exception e){InstallJournal.write(a,r.version,"failed: "+e.getMessage());ui.post(()->{busy=false;if(!closed){badge.setText("↑");message(e.getMessage());}});}finally{part.delete();}});}
    static String hexDigest(MessageDigest sha){StringBuilder hex=new StringBuilder();for(byte b:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));return hex.toString();}
    static Set<String> signers(PackageInfo p){android.content.pm.Signature[] signatures=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;Set<String> set=new HashSet<>();if(signatures!=null)for(android.content.pm.Signature s:signatures)set.add(s.toCharsString());return set;}
    void message(String m){if(visible&&!closed)new RelayDialog(a).setTitle("Update unavailable").setMessage(m==null?"Try again later.":m).setPositiveButton("OK",null).show();}
}
