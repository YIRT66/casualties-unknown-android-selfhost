import zipfile as z,hashlib,pathlib,copy
import sys
base=pathlib.Path(sys.argv[1])
assert hashlib.sha256(base.read_bytes()).hexdigest()=='a13f29d70cd2624c4b75cbc78d7b1071896830af35097610a96ea9659202d9e5'
with z.ZipFile(base) as old,z.ZipFile('manifest.apk') as shell,z.ZipFile('raw.apk','w',allowZip64=True) as out:
 for f in old.infolist():
  name=f.filename
  if name.startswith('META-INF/') and name.upper().endswith(('.MF','.SF','.RSA','.EC','.DSA')): continue
  if name=='AndroidManifest.xml': data=shell.read(name)
  elif name=='resources.arsc':
   # Preserve all Unity resource IDs and paths, renaming only ResTable_package.name.
   import struct
   data=bytearray(old.read(name))
   off=struct.unpack_from('<H',data,2)[0]
   found=0
   while off<len(data):
    kind,header,size=struct.unpack_from('<HHI',data,off)
    assert size>=header>=8 and off+size<=len(data)
    if kind==0x200 and struct.unpack_from('<I',data,off+8)[0]==127:
     start=off+12
     assert data[start:start+256].decode('utf-16le').rstrip(chr(0))=='com.Orsoniks.CasualtiesUnknown.dualrender'
     data[start:start+256]='com.Orsoniks.CasualtiesUnknown.furuwu'.encode('utf-16le').ljust(256,bytes(1))
     found+=1
    off+=size
   assert found==1
  elif name=='classes2.dex':data=pathlib.Path('dex30/classes.dex').read_bytes()
  elif name=='assets/bin/Data/Managed/Metadata/global-metadata.dat':
   data=old.read(name)
   a=b'com.orsoniks.casualtiesunknown.dualgame://web-login'
   b=b'com.orsoniks.casualtiesunknown.furugame://web-login'
   assert len(a)==len(b) and data.count(a)==1
   data=data.replace(a,b)
  else:data=old.read(name)
  info=copy.copy(f);info.extra=b''
  out.writestr(info,data,compresslevel=3)
