package com.relaymusic.player;
import java.io.File;
import java.util.Collections;
import org.json.JSONObject;
public class BrowseIndexTest {
    static int calls;
    static class Song extends File {
        Song(int i){super("t"+i+".audio");}
        public boolean isFile(){calls++;return true;}
        public long length(){calls++;return 23;}
    }
    public static void main(String[] args)throws Exception{
        for(int count:new int[]{250,1000}){
            calls=0;
            File[] files=new File[count];
            JSONObject tracks=new JSONObject();
            for(int i=0;i<count;i++){
                files[i]=new Song(i);
                tracks.put("t"+i,new JSONObject().put("title","Track "+i).put("artist","AURA").put("duration",60).put("used",i));
            }
            BrowseIndex view=BrowseIndex.create(1,tracks,Collections.emptyList(),files,id->id+".audio");
            if(view.bytes!=23L*count||view.seconds!=60L*count||view.saved.size()!=count||!view.saved.get(0).getString("id").equals("t"+(count-1)))throw new AssertionError();
            int initial=calls,hits=0;
            String[] terms={"aura","track 249"};
            for(int j=0;j<100;j++)for(JSONObject row:view.saved)if(view.matches(row.getString("id"),terms))hits++;
            if(hits!=100||initial!=count*2||calls!=initial)throw new AssertionError();
            System.out.println(count+" tracks, "+initial+" initial file checks, "+(calls-initial)+" further checks in 100 searches");
        }
        if(SpectrumSignal.bassDrive(.10f,1f,.1f)!=0||SpectrumSignal.bassDrive(.15f,1f,.7f)>.05f||SpectrumSignal.bassDrive(.67f,1f,.5f)<.85f)throw new AssertionError();
    }
}
