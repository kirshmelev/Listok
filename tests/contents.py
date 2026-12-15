"""Tiny parser fixtures. The binary sample only contains fields used by Listok."""
from pathlib import Path
from struct import pack_into
from zipfile import ZipFile

root = Path("samples/contents")
root.mkdir(parents=True, exist_ok=True)
(root/"Title.rtf").write_text(r"{\rtf1\pard\outlinelevel0 Start\par\pard Text\par}")
(root/"Title.html").write_text("<html><body><br><h2>Start</h2><p>Text")
(root/"Title.xhtml").write_text("<html><body><h2>Start</h2><p>Text</p></body></html>")
(root/"Title.fb2").write_text("<FictionBook><body><section><title><p>Start</p></title><p>Text</p></section></body></FictionBook>")
with ZipFile(root/"Title.odt", "w") as archive:
    archive.writestr("content.xml", "<body xmlns:text='urn:text'><text:h>Start</text:h><text:p>Text</text:p></body>")

# Compound file with one FAT sector, one directory, WordDocument and 0Table.
raw = bytearray(19*512)
raw[:8] = bytes.fromhex("d0cf11e0a1b11ae1")
pack_into("<H",raw,30,9)
pack_into("<ii",raw,44,1,1)
pack_into("<i",raw,60,-2)
pack_into("<i",raw,76,0)
pack_into("<18i",raw,512,-3,-2,*range(3,10),-2,*range(11,18),-2)
for i,(name,first,length) in enumerate([("Root Entry",-2,0),("WordDocument",2,4096),("0Table",10,4096)]):
    off=1024+128*i
    key=(name+"\0").encode("utf-16le")
    raw[off:off+len(key)]=key
    pack_into("<H",raw,off+64,len(key))
    pack_into("<ii",raw,off+116,first,length)

word, table = 1536, 5632
content="Start\rText\r"
pack_into("<i",raw,word+76,len(content))
pack_into("<ii",raw,word+258,40,12)
pack_into("<i",raw,word+418,0)
raw[word+1024:word+1024+len(content)*2]=content.encode("utf-16le")
pack_into("<BiiiHiH",raw,table,2,16,0,len(content),0,1024,0)
pack_into("<iii",raw,table+40,1024,1046,3)
page=word+1536
pack_into("<iiiB",raw,page,1024,1036,1046,120)
pack_into("<BH",raw,page+240,3,1)
raw[page+511]=2
(root/"Title.doc").write_bytes(raw)
