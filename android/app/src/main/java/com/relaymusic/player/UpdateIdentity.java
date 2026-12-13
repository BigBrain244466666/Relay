package com.relaymusic.player;
import java.util.Set;
/** Missing archive certificate metadata is not proof of a mismatch. Android's installer always enforces signatures. */
final class UpdateIdentity {
    static String error(String installed,String incoming,long current,long next,Set<String> oldKeys,Set<String> newKeys){
        if(incoming==null||!installed.equals(incoming))return "APK package identity does not match";
        if(next<=current)return "APK version code is not newer";
        if(!oldKeys.isEmpty()&&!newKeys.isEmpty()&&!oldKeys.equals(newKeys))return "APK signing certificate does not match";
        return null;
    }
}
