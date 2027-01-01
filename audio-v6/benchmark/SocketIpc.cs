using System;
using System.Net;
using System.Net.Sockets;
using System.IO;
using System.Text;
using System.Diagnostics;
namespace RelayBench {
 public static class SocketIpc {
  static int Left(Stopwatch sw,int ms) {
   int left=ms-(int)sw.ElapsedMilliseconds;
   if(left<=0) throw new TimeoutException("Socket deadline exceeded");
   return left;
  }
  static byte[] Read(NetworkStream stream,int n,Stopwatch sw,int ms) {
   byte[] b=new byte[n]; int at=0;
   while(at<n) {stream.ReadTimeout=Left(sw,ms); int got=stream.Read(b,at,n-at); if(got==0)throw new EndOfStreamException();at+=got;}
   return b;
  }
  public static string Exchange(int port,string json,int ms) {
   byte[] data=new UTF8Encoding(false,true).GetBytes(json);
   if(port<1 || port>65535 || data.Length==0 || data.Length>4096 || ms<=0)throw new ArgumentException("Invalid socket arguments");
   Stopwatch sw=Stopwatch.StartNew();
   using(var client=new TcpClient(AddressFamily.InterNetwork)) {
    var conn=client.BeginConnect(IPAddress.Loopback,port,null,null);
    using(var wait=conn.AsyncWaitHandle) {if(!wait.WaitOne(Left(sw,ms)))throw new TimeoutException("Connect timed out");client.EndConnect(conn);}
    client.NoDelay=true;
    using(var stream=client.GetStream()) {
     byte[] length=BitConverter.GetBytes(IPAddress.HostToNetworkOrder(data.Length));
     stream.WriteTimeout=Left(sw,ms);stream.Write(length,0,4);
     stream.WriteTimeout=Left(sw,ms);stream.Write(data,0,data.Length);
     int n=IPAddress.NetworkToHostOrder(BitConverter.ToInt32(Read(stream,4,sw,ms),0));
     if(n<=0 || n>8*1024*1024)throw new InvalidDataException("Invalid response size");
     return new UTF8Encoding(false,true).GetString(Read(stream,n,sw,ms));
    }
   }
  }
 }
}
