package com.relaymusic.player;

import android.bluetooth.*;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Authenticated RFCOMM receiver, restricted to the computer explicitly chosen by the user. */
final class NearbyBluetooth implements AutoCloseable {
    static final UUID SERVICE=UUID.fromString("655ae6ef-0d82-4ce5-91fd-9a09291df006");
    interface Host {
        boolean reserve() throws Exception;
        void release();
        JSONObject inventory() throws Exception;
        File temp();
        void checkSpace(long size) throws Exception;
        int importFile(File file) throws Exception;
        void progress(long n,long total,long ms);
        void status(String message);
    }
    private final BluetoothAdapter adapter; private final String trusted; private final Host host;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private volatile boolean closed; private volatile BluetoothServerSocket server; private volatile BluetoothSocket active;
    NearbyBluetooth(BluetoothAdapter a,String trusted,Host h){adapter=a;this.trusted=trusted;host=h;}
    void start(){Thread t=new Thread(this::listen,"Relay-nearby");t.setDaemon(true);t.start();}
    private void listen(){try{
        BluetoothServerSocket s=adapter.listenUsingRfcommWithServiceRecord("Relay Music Sync",SERVICE);server=s;
        if(closed){s.close();return;}host.status("Bluetooth sync ready • keep Relay open");
        while(!closed){BluetoothSocket socket=s.accept();active=socket;try{if(closed)break;BluetoothDevice remote=socket.getRemoteDevice();if(remote.getBondState()==BluetoothDevice.BOND_BONDED&&trusted.equalsIgnoreCase(remote.getAddress()))handle(socket);}catch(Exception e){if(!closed)host.status("Bluetooth: "+e.getMessage());}finally{try{socket.close();}catch(IOException ignored){}active=null;}}
    }catch(Exception e){if(!closed)host.status("Bluetooth unavailable: "+e.getMessage());}finally{close();}}
    private void json(DataOutputStream out,JSONObject value)throws Exception{byte[] b=value.toString().getBytes(StandardCharsets.UTF_8);if(b.length>2_000_000)throw new IOException("Phone inventory too large");out.writeInt(b.length);out.write(b);out.flush();}
    private void handle(BluetoothSocket socket)throws Exception{
        Runnable expire=()->{try{socket.close();}catch(IOException ignored){}};
        timer.postDelayed(expire,60000);boolean reserved=false;File temp=null;
        DataInputStream in=new DataInputStream(new BufferedInputStream(socket.getInputStream(),65536));DataOutputStream out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        try{
            if(in.readInt()!=0x524c5931)throw new IOException("Invalid Relay Bluetooth protocol");int command=in.readUnsignedByte();
            if(command!=1&&command!=2)throw new IOException("Unknown sync request");
            if(!host.reserve())throw new IOException("Phone is busy; try again when current operation completes");reserved=true;
            if(command==1){json(out,host.inventory());return;}
            long size=in.readLong();if(size<=0||size>2_100_000_000L)throw new IOException("Invalid bundle size");host.checkSpace(size);temp=host.temp();json(out,new JSONObject().put("ready",true));
            long n=0,start=android.os.SystemClock.elapsedRealtime(),last=0;byte[] b=new byte[65536];
            try(OutputStream file=new BufferedOutputStream(new FileOutputStream(temp),65536)){while(n<size){int k=in.read(b,0,(int)Math.min(b.length,size-n));if(k<0)throw new EOFException("Incomplete Bluetooth transfer");file.write(b,0,k);n+=k;timer.removeCallbacks(expire);timer.postDelayed(expire,60000);long now=android.os.SystemClock.elapsedRealtime();if(now-last>=750){host.progress(n,size,now-start);last=now;}}}
            timer.removeCallbacks(expire);timer.postDelayed(expire,180000);int count=host.importFile(temp);json(out,new JSONObject().put("received",true).put("count",count));host.status("Synced • "+count+" new tracks ready offline");
        }catch(Exception e){try{json(out,new JSONObject().put("error",String.valueOf(e.getMessage())));}catch(Exception ignored){}throw e;}finally{timer.removeCallbacks(expire);if(temp!=null)temp.delete();if(reserved)host.release();}
    }
    @Override public void close(){closed=true;BluetoothServerSocket s=server;BluetoothSocket a=active;try{if(s!=null)s.close();}catch(IOException ignored){}try{if(a!=null)a.close();}catch(IOException ignored){}}
}
