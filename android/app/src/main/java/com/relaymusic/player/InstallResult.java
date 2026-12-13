package com.relaymusic.player;
import android.content.*;import android.content.pm.PackageInstaller;import android.widget.Toast;
public final class InstallResult extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){String version=i.getStringExtra("relayTarget");if(version==null||!version.equals(InstallJournal.prefs(c).getString("installTarget","")))return;
  int status=i.getIntExtra(PackageInstaller.EXTRA_STATUS,PackageInstaller.STATUS_FAILURE);
  if(status==PackageInstaller.STATUS_PENDING_USER_ACTION){Intent confirm=i.getParcelableExtra(Intent.EXTRA_INTENT);InstallJournal.write(c,version,"awaiting confirmation");if(confirm!=null)try{c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}catch(Exception e){InstallJournal.write(c,version,"confirmation unavailable; use browser download");}return;}
  String message=status==PackageInstaller.STATUS_SUCCESS?"installed":"installation failed ("+status+"): "+i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);InstallJournal.write(c,version,message);if(status!=PackageInstaller.STATUS_SUCCESS)Toast.makeText(c,message,Toast.LENGTH_LONG).show();
 }
}
