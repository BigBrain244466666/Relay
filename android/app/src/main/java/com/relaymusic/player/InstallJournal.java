package com.relaymusic.player;
import android.app.PendingIntent;import android.content.*;import android.content.pm.PackageInstaller;import android.os.Build;import java.io.*;
final class InstallJournal {
 static android.content.SharedPreferences prefs(Context c){return c.getSharedPreferences("release-updates",0);}
 static void write(Context c,String version,String stage){prefs(c).edit().putString("installTarget",version).putString("installStage",stage).putLong("installTime",System.currentTimeMillis()).commit();}
 static String status(Context c){return prefs(c).getString("installStage","No update attempted");}
 static boolean interrupted(Context c){return UpdatePolicy.interrupted(status(c));}
 static void reconcile(Context c){String target=prefs(c).getString("installTarget","");if(!target.isEmpty()&&ReleaseVersion.compare(ReleaseUpdates.CURRENT,target)>=0)write(c,target,"installed");}
 static void stage(Context c,String version,File apk)throws Exception{
  PackageInstaller installer=c.getPackageManager().getPackageInstaller();PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);params.setAppPackageName(c.getPackageName());params.setSize(apk.length());if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(prefs(c).getBoolean("automatic",false)?PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED:PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
  write(c,version,"session staging");int id=installer.createSession(params);boolean committed=false;
  try(PackageInstaller.Session session=installer.openSession(id)){
   try(InputStream in=new FileInputStream(apk);OutputStream out=session.openWrite("base.apk",0,apk.length())){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Update interrupted");out.write(b,0,n);}session.fsync(out);}
   Intent callback=new Intent(c,InstallResult.class).putExtra("relayTarget",version);int flags=PendingIntent.FLAG_UPDATE_CURRENT;if(Build.VERSION.SDK_INT>=31)flags|=PendingIntent.FLAG_MUTABLE;
   PendingIntent result=PendingIntent.getBroadcast(c,id,callback,flags);write(c,version,"awaiting installation");session.commit(result.getIntentSender());committed=true;
  }finally{if(!committed)try{installer.abandonSession(id);}catch(Exception ignored){}}
 }
}
