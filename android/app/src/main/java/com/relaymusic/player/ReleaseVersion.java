package com.relaymusic.player;
final class ReleaseVersion {
    static int[] parse(String s){if(s==null||!s.matches("v?[0-9]{1,8}\\.[0-9]{1,8}\\.[0-9]{1,8}"))return null;String[] p=s.replaceFirst("^v","").split("\\.");return new int[]{Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2])};}
    static int compare(String a,String b){int[] x=parse(a),y=parse(b);if(x==null||y==null)return 0;for(int i=0;i<3;i++){int c=Integer.compare(x[i],y[i]);if(c!=0)return c;}return 0;}
}
