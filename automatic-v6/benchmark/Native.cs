using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Runtime.InteropServices;
namespace RelayBench {
    public sealed class ProcRow {
        public int Pid, Parent;
        public string Name;
        public long? Created, Cpu;
        public ulong? PrivateBytes, WorkingBytes;
    }
    public static class Native {
        [StructLayout(LayoutKind.Sequential, CharSet=CharSet.Unicode)]
        struct Entry {
            public uint size, usage, pid;
            public UIntPtr heap;
            public uint module, threads, parent;
            public int priority;
            public uint flags;
            [MarshalAs(UnmanagedType.ByValTStr, SizeConst=260)] public string exe;
        }
        [StructLayout(LayoutKind.Sequential)]
        struct Mem {
            public uint size, faults;
            public UIntPtr peakWorking, working, peakPaged, paged, peakNonPaged, nonPaged, pagefile, peakPagefile, privateUsage;
        }
        [DllImport("kernel32.dll", SetLastError=true)] static extern IntPtr CreateToolhelp32Snapshot(uint flags,uint pid);
        [DllImport("kernel32.dll", SetLastError=true, CharSet=CharSet.Unicode)] static extern bool Process32FirstW(IntPtr h,ref Entry e);
        [DllImport("kernel32.dll", SetLastError=true, CharSet=CharSet.Unicode)] static extern bool Process32NextW(IntPtr h,ref Entry e);
        [DllImport("kernel32.dll", SetLastError=true)] static extern IntPtr OpenProcess(uint access,bool inherit,uint pid);
        [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr h);
        [DllImport("kernel32.dll", SetLastError=true)] static extern bool GetProcessTimes(IntPtr h,out long create,out long exit,out long kernel,out long user);
        [DllImport("psapi.dll", SetLastError=true)] static extern bool GetProcessMemoryInfo(IntPtr h,ref Mem mem,uint size);
        public static ProcRow[] Snapshot() {
            long cutoff=DateTime.UtcNow.ToFileTimeUtc();
            IntPtr snap=CreateToolhelp32Snapshot(2,0);
            if(snap==new IntPtr(-1)) throw new Win32Exception(Marshal.GetLastWin32Error());
            var rows=new List<ProcRow>();
            try {
                Entry e=new Entry(); e.size=(uint)Marshal.SizeOf(typeof(Entry));
                if(!Process32FirstW(snap,ref e)) throw new Win32Exception(Marshal.GetLastWin32Error());
                do {
                    var r=new ProcRow{Pid=(int)e.pid,Parent=(int)e.parent,Name=e.exe};
                    // Query time and memory using the SAME handle (never mix reused PID counters).
                    IntPtr p=OpenProcess(0x1000,false,e.pid);
                    if(p!=IntPtr.Zero) {
                        try {
                            long start,exit,k,u;
                            if(GetProcessTimes(p,out start,out exit,out k,out u) && start>0 && start<=cutoff) {
                                r.Created=start; r.Cpu=k+u;
                                Mem m=new Mem(); m.size=(uint)Marshal.SizeOf(typeof(Mem));
                                if(GetProcessMemoryInfo(p,ref m,m.size)) {
                                    r.PrivateBytes=m.privateUsage.ToUInt64(); r.WorkingBytes=m.working.ToUInt64();
                                }
                            }
                        } finally { CloseHandle(p); }
                    }
                    rows.Add(r);
                    e.size=(uint)Marshal.SizeOf(typeof(Entry));
                } while(Process32NextW(snap,ref e));
                int err=Marshal.GetLastWin32Error();
                if(err!=18 && err!=0) throw new Win32Exception(err);
            } finally { CloseHandle(snap); }
            return rows.ToArray();
        }
    }
}

