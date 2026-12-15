from pathlib import Path
from zipfile import ZipFile
root=Path("samples")
root.mkdir(exist_ok=True)
def archive(name,files):
 with ZipFile(root/name,'w') as z:
  for f,s in files.items(): z.writestr(f,s)
s="Северный ветер дул со стороны моря. У самого берега начиналась тропа, и за поворотом уже были видны огни маяка."
fb='<FictionBook><description><title-info><book-title>Hidden</book-title></title-info></description><body><section><title><p>Глава 1. Маяк</p></title>'+('<p>'+s+'</p>')*40+'<title><p>Глава 2. Утро</p></title><p>Test word</p></section></body></FictionBook>'
(root/'North.fb2').write_text(fb,encoding="utf-8")
archive('Novel.fb2.zip',{'book.fb2':fb})
archive('Wind.docx',{'word/document.xml':'<w:document xmlns:w="urn:test"><w:body><w:p><w:r><w:t>'+s+'</w:t></w:r></w:p></w:body></w:document>'})
archive('Sea.odt',{'content.xml':'<body><p>'+s+'</p></body>'})
archive('Ocean.epub',{'META-INF/container.xml':'<container><rootfile full-path="Book/content.opf"/></container>','Book/content.opf':'<package><manifest><item id="a" href="one.xhtml"/><item id="b" href="two.xhtml"/></manifest><spine><itemref idref="b"/><itemref idref="a"/></spine></package>','Book/one.xhtml':'<html><body><p>End</p></body></html>','Book/two.xhtml':'<html><body><h1>Ocean</h1><p>'+s+'</p></body></html>'})
for f,t in [('Book.txt',s),('Index.md','# Заголовок\n'+s),('About.html','<html><p>'+s+'</p></html>'),('File.rtf',r"{\rtf1\ansi\ansicpg1251 \'cf\'f0\'e8\'e2\'e5\'f2}")]:
 (root/f).write_text(t,encoding="utf-8")
obs=['<< /Type /Catalog /Pages 2 0 R >>','<< /Type /Pages /Count 3 /Kids [4 0 R 6 0 R 8 0 R] >>','<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>']
for i in range(3):
 t='BT /F1 28 Tf 40 720 Td (Field notes '+str(i+1)+') Tj /F1 16 Tf 0 -45 Td (Morning light over the water.) Tj 0 -28 Td (Waves and wind on the shore.) Tj 0 -28 Td (A lighthouse in the distance.) Tj ET' if i<2 else ''
 obs+=['<< /Type /Page /Parent 2 0 R /Resources << /Font << /F1 3 0 R >> >> /MediaBox [0 0 540 800] /Contents '+str(5+i*2)+' 0 R >>','<< /Length '+str(len(t))+' >>\nstream\n'+t+'\nendstream']
o='%PDF-1.4\n';x='xref\n0 10\n0000000000 65535 f \n'
for i,t in enumerate(obs):
 x+=f'{len(o):010d} 00000 n \n';o+=f'{i+1} 0 obj\n{t}\nendobj\n'
(root/'Field.pdf').write_bytes((o+x+'trailer\n<< /Size 10 /Root 1 0 R >>\nstartxref\n'+str(len(o))+'\n%%EOF\n').encode())