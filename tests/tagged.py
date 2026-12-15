from pathlib import Path
import zlib
root=Path("samples")
root.mkdir(exist_ok=True)
o={}
def obj(i,s):
 o[i]=s.encode("ascii") if isinstance(s,str) else s
def stream(i,data,meta=""):
 data=zlib.compress(data)
 obj(i,(f"<< {meta} /Length {len(data)} /Filter /FlateDecode >>\nstream\n").encode()+data+b'\nendstream')
obj(1,'<< /Type /Catalog /Pages 2 0 R /MarkInfo << /Marked true >> /Outlines 25 0 R /StructTreeRoot 12 0 R >>')
obj(2,'<< /Type /Pages /Count 4 /Kids [4 0 R 6 0 R 8 0 R 10 0 R] >>')
obj(3,'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>')
for k,(w,h) in enumerate([(600,760),(900,425),(450,450),(420,1150)]):
 i=4+k*2
 obj(i,f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {w} {h}] /Resources << /Font << /F1 3 0 R >> /XObject << /Im 24 0 R >> >> /StructParents {k} /Contents {i+1} 0 R >>')
 if k>0:stream(i+1,f"BT /F1 24 Tf 30 {h-40} Td (Page {k+1}  {w} x {h}) Tj ET".encode())
def mark(tag,num,x,y,s,sz=20):
 return f"/{tag} <</MCID {num}>> BDC BT /F1 {sz} Tf {x} {y} Td ({s}) Tj ET EMC\n"
data=mark('H1',0,40,690,'Summer timetable',32)+mark('P',1,40,628,'The following stations have a new timetable from June to August.')
for i,s in enumerate(['Station','Time','Central','12:00']):
 data+=mark('TH' if i<2 else 'TD',i+2,40+240*(i%2),550-50*(i//2),s)
data+='/Figure <</MCID 6>> BDC q 210 0 0 110 40 310 cm /Im Do Q EMC\n'
data+=mark('H2',7,40,70,'Later trains',24)
stream(5,data.encode())
obj(12,'<< /Type /StructTreeRoot /K [13 0 R 14 0 R 15 0 R 22 0 R 27 0 R] /ParentTree 23 0 R >>')
for i,(kind,par,k) in enumerate([('H1',12,'0'),('P',12,'1'),('Table',12,'[16 0 R 19 0 R]'),('TR',15,'[17 0 R 18 0 R]'),('TH',16,'2'),('TH',16,'3'),('TR',15,'[20 0 R 21 0 R]'),('TD',19,'4'),('TD',19,'5'),('Figure',12,'6 /Alt (Train route diagram)')],13):
 obj(i,f'<< /Type /StructElem /S /{kind} /Pg 4 0 R /K {k} /P {par} 0 R >>')
obj(23,'<< /Nums [0 [13 0 R 14 0 R 17 0 R 18 0 R 20 0 R 21 0 R 22 0 R 27 0 R]] >>')
stream(24,bytes.fromhex("22aa99448866"),"/Type /XObject /Subtype /Image /ColorSpace /DeviceRGB /Width 2 /Height 1 /BitsPerComponent 8")
obj(25,'<< /Type /Outlines /First 26 0 R /Last 26 0 R /Count 1 >>')
obj(26,'<< /Parent 25 0 R /Title (Last page) /A << /S /GoTo /D [10 0 R /Fit] >> >>')
obj(27,'<< /Type /StructElem /S /H2 /Pg 4 0 R /K 7 /P 12 0 R >>')
data=b'%PDF-1.7\n'
xref=f'xref\n0 {len(o)+1}\n0000000000 65535 f \n'
for i in range(1,len(o)+1):
 xref+=f'{len(data):010d} 00000 n \n'
 data+=f'{i} 0 obj\n'.encode()+o[i]+b'\nendobj\n'
(root/'A0-tags.pdf').write_bytes(data+(xref+f'trailer\n<< /Size {len(o)+1} /Root 1 0 R >>\nstartxref\n{len(data)}\n%%EOF\n').encode())
