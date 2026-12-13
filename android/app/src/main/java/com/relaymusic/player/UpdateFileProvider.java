package com.relaymusic.player;
import android.content.*;import android.database.*;import android.net.Uri;import android.os.ParcelFileDescriptor;import android.provider.OpenableColumns;import java.io.*;
public final class UpdateFileProvider extends ContentProvider {
    static File file(Context c){return new File(new File(c.getCacheDir(),"relay-updates"),"update.apk");}
    private File checked(Uri u){if(!"/update.apk".equals(u.getPath()))throw new IllegalArgumentException("Invalid update URI");return file(getContext());}
    public boolean onCreate(){return true;}
    public String getType(Uri u){checked(u);return "application/vnd.android.package-archive";}
    public Cursor query(Uri u,String[] projection,String selection,String[] args,String order){File f=checked(u);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor c=new MatrixCursor(cols);Object[] values=new Object[cols.length];for(int i=0;i<cols.length;i++)values[i]=OpenableColumns.DISPLAY_NAME.equals(cols[i])?"Relay-update.apk":OpenableColumns.SIZE.equals(cols[i])?f.length():null;c.addRow(values);return c;}
    public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new SecurityException("Read only");return ParcelFileDescriptor.open(checked(u),ParcelFileDescriptor.MODE_READ_ONLY);}
    public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
