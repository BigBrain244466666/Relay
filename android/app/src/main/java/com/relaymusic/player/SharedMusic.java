package com.relaymusic.player;

import android.content.ContentResolver;
import android.database.Cursor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.provider.DocumentsContract;
import org.json.JSONObject;
import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;

/** Verified copies to a user-selected shared folder. Never deletes private music or existing documents. */
final class SharedMusic {
    static String[] format(File f) {
        MediaExtractor ex=new MediaExtractor();
        try {ex.setDataSource(f.getAbsolutePath());for(int i=0;i<ex.getTrackCount();i++){
            String m=ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);if(m==null)continue;
            switch(m){case "audio/mpeg":return new String[]{"audio/mpeg",".mp3"};case "audio/mp4a-latm":return new String[]{"audio/mp4",".m4a"};case "audio/opus":return new String[]{"audio/ogg",".opus"};case "audio/vorbis":return new String[]{"audio/ogg",".ogg"};case "audio/flac":return new String[]{"audio/flac",".flac"};case "audio/raw":return new String[]{"audio/wav",".wav"};default:break;}
        }}catch(Exception ignored){}finally{try{ex.release();}catch(Exception ignored){}}
        return new String[]{"application/octet-stream",".audio"};
    }
    // Determine container before the codec: Opus may be in WebM, AAC may be raw ADTS.
    static String[] container(File f) throws IOException {
        byte[] b=new byte[16];int n;try(InputStream in=new FileInputStream(f)){n=in.read(b);}if(n>=12&&b[4]=='f'&&b[5]=='t'&&b[6]=='y'&&b[7]=='p')return new String[]{"audio/mp4",".m4a"};
        if(n>=4&&(b[0]&255)==0x1a&&(b[1]&255)==0x45&&(b[2]&255)==0xdf&&(b[3]&255)==0xa3)return new String[]{"audio/webm",".webm"};
        if(n>=4&&b[0]=='O'&&b[1]=='g'&&b[2]=='g'&&b[3]=='S')return new String[]{"audio/ogg",".ogg"};
        if(n>=4&&b[0]=='f'&&b[1]=='L'&&b[2]=='a'&&b[3]=='C')return new String[]{"audio/flac",".flac"};
        if(n>=12&&b[0]=='R'&&b[1]=='I'&&b[2]=='F'&&b[3]=='F'&&b[8]=='W'&&b[9]=='A'&&b[10]=='V'&&b[11]=='E')return new String[]{"audio/wav",".wav"};
        if(n>=2&&(b[0]&255)==255&&(b[1]&0xf6)==0xf0)return new String[]{"audio/aac",".aac"};
        return format(f);
    }
    static String hash(InputStream in)throws Exception{if(in==null)throw new IOException("Cannot read copied audio");try(InputStream src=in){MessageDigest sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];int n;while((n=src.read(b))!=-1)sha.update(b,0,n);StringBuilder s=new StringBuilder();for(byte v:sha.digest())s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}}
    static String clean(String s){s=s.replaceAll("[^\\p{L}\\p{N} ._()-]","_").trim().replaceAll("[. ]+$", "");return s.isEmpty()?"Track":s.substring(0,Math.min(70,s.length()));}
    static Uri find(ContentResolver cr,Uri tree,String name)throws IOException{String root=DocumentsContract.getTreeDocumentId(tree);Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,root);try(Cursor rows=cr.query(children,new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)){if(rows==null)throw new IOException("Cannot read music folder");while(rows.moveToNext())if(name.equals(rows.getString(1)))return DocumentsContract.buildDocumentUriUsingTree(tree,rows.getString(0));}return null;}
    static void copy(Library lib,Uri tree,JSONObject row)throws Exception{
        File source=lib.audio(row.getString("id"));if(!source.isFile()||source.length()==0)throw new IOException("Saved audio missing");String sha=OfflineExchange.hash(source);String[] fmt=container(source);String name=clean(row.optString("title","Track"))+" -- "+Library.key(row.getString("id")).substring(0,12)+"-"+sha.substring(0,12)+fmt[1];ContentResolver cr=lib.context.getContentResolver();Uri existing=find(cr,tree,name);if(existing!=null){if(!sha.equals(hash(cr.openInputStream(existing))))throw new IOException("Existing shared copy differs; no files overwritten");return;}
        Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));Uri out=DocumentsContract.createDocument(cr,parent,fmt[0],name);if(out==null)throw new IOException("Cannot create shared audio file");boolean verified=false;
        try{OutputStream raw=cr.openOutputStream(out,"w");if(raw==null)throw new IOException("Cannot write shared audio");try(OutputStream dest=raw;InputStream in=new FileInputStream(source)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)dest.write(b,0,n);}if(!sha.equals(hash(cr.openInputStream(out))))throw new IOException("Shared copy checksum failed");verified=true;}
        finally{if(!verified)try{DocumentsContract.deleteDocument(cr,out);}catch(Exception ignored){}}
    }
    static int exportAll(Library lib,Uri tree)throws Exception{synchronized(Library.LOCK){int n=0;lib.recoverOrphans();for(JSONObject row:lib.saved()){copy(lib,tree,row);n++;}lib.prefs.edit().putString("sharedMusicFolder",tree.toString()).putString("sharedMusicStatus","Verified "+n+" tracks").commit();return n;}}
    static void afterSave(Library lib,JSONObject row){String folder=lib.prefs.getString("sharedMusicFolder","");if(folder.isEmpty())return;try{copy(lib,Uri.parse(folder),row);lib.prefs.edit().putString("sharedMusicStatus","Last copy verified").apply();}catch(Exception e){lib.prefs.edit().putString("sharedMusicStatus","Copy failed; private audio kept: "+e.getMessage()).apply();}}
}
