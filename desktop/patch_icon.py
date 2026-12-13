"""Replace the final PE resource section with icons and version metadata.
No external resource compiler required. Run before any Authenticode signing.
"""
import json, pathlib, struct, sys
P=pathlib.Path(__file__).parent
pack=struct.pack
u16=lambda b,p:struct.unpack_from('<H',b,p)[0]
u32=lambda b,p:struct.unpack_from('<I',b,p)[0]
def align(n,a=4): return (n+a-1)//a*a
def wide(s): return (s+'\0').encode('utf-16le')
def block(key,value=b'',children=(),kind=0):
    b=bytearray(pack('<HHH',0,len(value)//2 if kind else len(value),kind)+wide(key)); b+=bytes(align(len(b))-len(b));b+=value
    for c in children:
        b+=bytes(align(len(b))-len(b)); b+=c
    struct.pack_into('<H',b,0,len(b));return bytes(b)
def version_info(version):
    a,b,c=map(int,version.split('.')); hi=(a<<16)|b;lo=c<<16
    fixed=pack('<13I',0xFEEF04BD,0x10000,hi,lo,hi,lo,0x3f,0,0x40004,1,0,0,0)
    strings={'CompanyName':'Relay Music','FileDescription':'Relay Music','FileVersion':version,'InternalName':'Relay Music','OriginalFilename':'Relay Music.exe','ProductName':'Relay Music','ProductVersion':version}
    table=block('040904B0',children=[block(k,wide(v),kind=1) for k,v in strings.items()],kind=1)
    return block('VS_VERSION_INFO',fixed,[block('StringFileInfo',children=[table],kind=1),block('VarFileInfo',children=[block('Translation',pack('<HH',1033,1200))],kind=1)])
def resources(va,version):
    icon=(P/'assets/relay.ico').read_bytes(); count=u16(icon,4);group=bytearray(icon[:6]);icons={}
    for i in range(count):
        e=icon[6+16*i:22+16*i]; length,offset=struct.unpack_from('<II',e,8);icons[i+1]={1033:icon[offset:offset+length]}; group+=e[:12]+pack('<H',i+1)
    tree={3:icons,14:{101:{1033:bytes(group)}},16:{1:{1033:version_info(version)}},6:{1:{1033:pack('<H',0)+pack('<H',len('Relay Music'))+'Relay Music'.encode('utf-16le')+pack('<H',0)*14}}}
    buf=bytearray();leaves=[]
    def reserve(n):
        o=len(buf);buf.extend(bytes(n));return o
    def directory(d):
        o=reserve(16+8*len(d));struct.pack_into('<H',buf,o+14,len(d))
        for j,(k,v) in enumerate(sorted(d.items())):
            if isinstance(v,dict): p=directory(v)|0x80000000
            else:p=reserve(16);leaves.append((p,v))
            struct.pack_into('<II',buf,o+16+j*8,k,p)
        return o
    directory(tree)
    for leaf,data in leaves:
        buf.extend(bytes(align(len(buf))-len(buf)));o=len(buf);buf.extend(data);struct.pack_into('<IIII',buf,leaf,va+o,len(data),0,0)
    return bytes(buf)
def patch(exe):
    b=bytearray(exe.read_bytes()); pe=u32(b,0x3c);assert b[pe:pe+4]==b'PE\0\0'; opt=pe+24;assert u16(b,opt)==0x20b
    n=u16(b,pe+6);sec=opt+u16(b,pe+20);p=sec+(n-1)*40;assert b[p:p+8].rstrip(b'\0')==b'.rsrc'
    oldsize,va,rawsize,raw=struct.unpack_from('<IIII',b,p+8);assert raw+rawsize==len(b),'Unexpected overlay or resource placement'
    version=json.loads((P/'assets/release.json').read_text())['version'];res=resources(va,version);rsize=align(len(res),u32(b,opt+36));b[raw:]=res+bytes(rsize-len(res));struct.pack_into('<IIII',b,p+8,len(res),va,rsize,raw)
    struct.pack_into('<I',b,opt+8,u32(b,opt+8)-rawsize+rsize);struct.pack_into('<I',b,opt+56,align(va+len(res),u32(b,opt+32)));struct.pack_into('<I',b,opt+64,0);struct.pack_into('<II',b,opt+112+2*8,va,len(res));exe.write_bytes(b)
    assert wide('Relay Music') in res and wide(version) in res; print('Verified icons, Relay Music file metadata, version',version)
if __name__=='__main__':patch(pathlib.Path(sys.argv[1]))
