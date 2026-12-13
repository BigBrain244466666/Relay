package com.relaymusic.player;
public class UpdatePolicyTest {public static void main(String[] args){
 if(!UpdatePolicy.legacy("HUAWEI",30)||!UpdatePolicy.legacy("Honor",35)||!UpdatePolicy.legacy("Samsung",29)||UpdatePolicy.legacy("Google",35))throw new AssertionError("legacy selection");
 if(UpdatePolicy.requiredBytes(64L*1024*1024)!=320L*1024*1024)throw new AssertionError("storage reserve");
 if(!UpdatePolicy.interrupted("awaiting confirmation")||!UpdatePolicy.interrupted("session staging")||UpdatePolicy.interrupted("installed"))throw new AssertionError("journal");
 try{UpdatePolicy.requiredBytes(0);throw new AssertionError("invalid size");}catch(IllegalArgumentException expected){}
 SearchMemo cache=new SearchMemo();cache.put("a|song","[]",1000);if(!"[]".equals(cache.get("a|song",1001))||cache.get("b|song",1001)!=null||cache.get("a|song",121000)!=null)throw new AssertionError("cache network or expiry");
 for(int i=0;i<13;i++)cache.put("q"+i,"[]",0);if(cache.get("q0",1)!=null||cache.get("q12",1)==null)throw new AssertionError("cache bound");
 System.out.println("Update compatibility, storage reserve, journal and search cache tests passed");
}}
