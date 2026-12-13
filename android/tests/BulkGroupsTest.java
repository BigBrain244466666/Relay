package com.relaymusic.player;
public class BulkGroupsTest {
    public static void main(String[] args){
        check(BulkGroups.addPlaylist("A, B", "C"),"A, B, C");
        check(BulkGroups.addPlaylist("A, B", "B"),"A, B");
        check(BulkGroups.addPlaylist(" , A, A, ", "B"),"A, B");
        check(BulkGroups.addPlaylist("", "First"),"First");
        check(BulkGroups.addPlaylist("A", ""),"A");
        System.out.println("5 Android playlist merge cases passed");
    }
    static void check(String a,String b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
}
