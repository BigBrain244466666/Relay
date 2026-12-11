"""Fix Go's COFF resource RVA relocation for embedded icon data, and verify bytes."""
import struct,sys,pathlib
exe=pathlib.Path(sys.argv[1]); b=bytearray(exe.read_bytes()); ico=pathlib.Path(__file__).parent/'assets'/'relay.ico'; icon=ico.read_bytes()
u16=lambda a,p:struct.unpack_from('<H',a,p)[0]
u32=lambda a,p:struct.unpack_from('<I',a,p)[0]
pe=u32(b,0x3c); assert b[pe:pe+4]==b'PE\0\0'; n=u16(b,pe+6); sec=pe+24+u16(b,pe+20)
for j in range(n):
 p=sec+j*40
 if b[p:p+8].rstrip(b'\0')==b'.rsrc':
  size,va,rawsize,raw=struct.unpack_from('<IIII',b,p+8);break
else:raise RuntimeError('No resource section')
section=bytes(b[raw:raw+size]); count=u16(icon,4)
def entries(off):
 n=u16(section,off+12)+u16(section,off+14)
 return [struct.unpack_from('<II',section,off+16+i*8) for i in range(n)]
def child(off,id):return next(v&0x7fffffff for k,v in entries(off) if k==id)
root_icons=child(0,3); root_groups=child(0,14); group=bytearray(icon[:6])
for i in range(count):
 e=icon[6+i*16:22+i*16]; length,offset=struct.unpack_from('<II',e,8); data=icon[offset:offset+length]; group+=e[:12]+struct.pack('<H',i+1)
 leaf=child(child(root_icons,i+1),1033); loc=section.find(data); assert loc>=0 and u32(section,leaf+4)==length
 struct.pack_into('<I',b,raw+leaf,va+loc)
leaf=child(child(root_groups,101),1033);loc=section.find(group);assert loc>=0 and u32(section,leaf+4)==len(group);struct.pack_into('<I',b,raw+leaf,va+loc)
exe.write_bytes(b);print('Verified and corrected',count,'icon sizes + icon group')
