package com.relaymusic.player;
final class UpdatePolicy {
 static boolean legacy(String manufacturer,int sdk){String m=manufacturer==null?"":manufacturer.toLowerCase(java.util.Locale.ROOT);return sdk<=29||m.contains("huawei")||m.contains("honor");}
 static long requiredBytes(long apk){if(apk<=0||apk>512L*1024*1024)throw new IllegalArgumentException("Invalid APK size");return 3*apk+128L*1024*1024;}
 static boolean interrupted(String stage){return stage.equals("session staging")||stage.equals("awaiting installation")||stage.equals("awaiting confirmation");}
}
