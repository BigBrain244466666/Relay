package com.relaymusic.player;

import android.content.Context;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.*;
import java.util.*;
import java.nio.file.*;

/** Only Android-supplied, app-owned directories. Never take paths from sync metadata. */
final class AudioVolumes {
    static final String SETTING="audioDestination";
    static final class Choice {
        final String key,label;
        final File dir;
        Choice(String key,String label,File dir){this.key=key;this.label=label;this.dir=dir;}
    }
    private static volatile List<Choice> mounted;
    static List<Choice> refresh(Context context){
        ArrayList<Choice> next=new ArrayList<>();
        next.add(new Choice("", "Phone storage",new File(context.getFilesDir(),"audio")));
        try{
            StorageManager manager=context.getSystemService(StorageManager.class);
            for(File parent:context.getExternalFilesDirs(null)){
                if(parent==null)continue;
                StorageVolume volume=manager.getStorageVolume(parent);
                if(volume==null||!volume.isRemovable()||volume.getUuid()==null)continue;
                String state=volume.getState();
                if(!Environment.MEDIA_MOUNTED.equals(state)&&!Environment.MEDIA_MOUNTED_READ_ONLY.equals(state))continue;
                next.add(new Choice(volume.getUuid(),volume.getDescription(context),new File(parent,"audio")));
            }
        }catch(RuntimeException ignored){}
        mounted=Collections.unmodifiableList(next);
        return mounted;
    }
    static List<Choice> all(Context c){
        List<Choice> paths=mounted;
        return paths==null?refresh(c):paths;
    }
    static File require(Context c,String key)throws IOException{
        for(Choice v:all(c))if(v.key.equals(key)){
            if(!key.isEmpty()&&!Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(v.dir.getParentFile())))
                throw new IOException("Selected card is missing or read-only.");
            if((!v.dir.isDirectory()&&!v.dir.mkdirs())||!v.dir.canWrite())
                throw new IOException("Cannot write to "+v.label+". Check storage settings.");
            return v.dir;
        }
        throw new IOException("Selected storage is unavailable. Reinsert the card or choose phone storage.");
    }
    static File find(Context c,String name){
        List<Choice> choices=all(c);
        for(Choice v:choices){
            File f=new File(v.dir,name);
            if(f.isFile())return f;
        }
        return new File(choices.get(0).dir,name);
    }
    static File[] files(Context context){
        ArrayList<File> result=new ArrayList<>();
        for(Choice v:all(context)){
            File[] fs=v.dir.listFiles();
            if(fs!=null)Collections.addAll(result,fs);
            else if(v.key.isEmpty()||v.dir.exists())throw new IllegalStateException("Cannot read "+v.label);
        }
        return result.toArray(new File[0]);
    }
    static void install(File part,File dest)throws IOException{
        // Replacements keep their existing volume. A choice may change during a transfer.
        Path target=dest.toPath(),source=part.toPath();
        Path temp=null;
        try{
            if(!source.startsWith(target.getParent())){
                temp=Files.createTempFile(target.getParent(),"incoming-",".part");
                Files.copy(source,temp,StandardCopyOption.REPLACE_EXISTING);
                if(Files.size(temp)!=Files.size(source))throw new IOException("Incomplete audio copy");
                source=temp;
            }
            Files.move(source,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            if(temp!=null)part.delete();
        }finally{if(temp!=null)Files.deleteIfExists(temp);}
    }
}
