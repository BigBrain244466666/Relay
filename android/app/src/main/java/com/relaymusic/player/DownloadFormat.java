package com.relaymusic.player;
final class DownloadFormat {
    static final String ORIGINAL="bestaudio[ext=m4a][protocol=https]/bestaudio[ext=webm][protocol=https]/bestaudio[protocol=https]";
    static String select(boolean small){return small?"bestaudio[protocol=https][abr<=96][ext=m4a]/bestaudio[protocol=https][abr<=96][ext=webm]/bestaudio[protocol=https][abr<=96]/"+ORIGINAL:ORIGINAL;}
}
