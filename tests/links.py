from pathlib import Path
from zipfile import ZipFile
root=Path("samples/links")
root.mkdir(exist_ok=True,parents=True)
def save(file,parts):
 with ZipFile(root/file,"w") as z:
  for path,value in parts.items(): z.writestr(path,value)
url="https://example.org/help"
body=f'<p>Visit <a href="{url}">help</a> and <a href="#end">chapter</a> now.</p>'
tail='<p>Next paragraph without a link. Another sentence for the scroll test.</p>'*40+'<p id="end">Destination chapter</p>'
(root/'A1.html').write_text('<html><body>'+body+tail+'</body></html>',encoding='utf8')
(root/'bad.html').write_text('<html><body><br>'+body+tail,encoding='utf8')
fb='<FictionBook xmlns:l="http://www.w3.org/1999/xlink"><body>'+body.replace('href','l:href')+tail+'</body></FictionBook>'
(root/'note.fb2').write_text(fb,encoding='utf8')
save('note.fb2.zip',{'note.fb2':fb})
save('test.odt',{'content.xml':'<doc xmlns:t="urn:x" xmlns:xlink="urn:y">'+body.replace('href','xlink:href')+'<t:p><t:bookmark-start t:name="end"/>Destination chapter</t:p></doc>'})
save('test.epub',{'META-INF/container.xml':'<container><rootfile full-path="Book/content.opf"/></container>','Book/content.opf':'<package><manifest><item id="a" href="one.xhtml"/><item id="b" href="two.xhtml"/></manifest><spine><itemref idref="a"/><itemref idref="b"/></spine></package>','Book/one.xhtml':'<html><body>'+body.replace('#end','two.xhtml#end')+'</body></html>','Book/two.xhtml':'<html><body>'+tail+'</body></html>'})
save('test.docx',{'word/document.xml':'<w:document xmlns:w="urn:word" xmlns:r="urn:rel"><w:body><w:p><w:r><w:t>Visit </w:t></w:r><w:hyperlink r:id="r1"><w:r><w:t>he</w:t></w:r><w:r><w:t>lp</w:t></w:r></w:hyperlink><w:r><w:t> and </w:t></w:r><w:hyperlink w:anchor="end"><w:r><w:t>chapter</w:t></w:r></w:hyperlink><w:r><w:t> now.</w:t></w:r></w:p><w:p><w:bookmarkStart w:name="end"/><w:r><w:t>Destination chapter</w:t></w:r></w:p></w:body></w:document>','word/_rels/document.xml.rels':f'<Relationships><Relationship Id="r1" Target="{url}" Type="urn:rel/hyperlink" TargetMode="External"/></Relationships>'})
(root/'test.rtf').write_text(r'{\rtf1 Visit {\field{\*\fldinst HYPERLINK "https://example.org/help"}{\fldrslt help}} and {\field{\*\fldinst HYPERLINK \\l "end"}{\fldrslt chapter}} now.\par {\*\bkmkstart end}Destination chapter}',encoding="ascii")
(root/'test.md').write_text(f'Visit [help]({url}) and [chapter](#destination-chapter) now.\n# Destination chapter',encoding='utf8')
(root/'test.txt').write_text('Сайт https://example.org/help, письмо name@example.org.',encoding='utf8')
objs=['<< /Type /Catalog /Pages 2 0 R >>','<< /Type /Pages /Count 3 /Kids [4 0 R 6 0 R 8 0 R] >>','<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>']
for i in range(3):
 text=['Visit help and chapter now.','Middle','Destination chapter'][i]
 stream=f"BT /F1 23 Tf 40 670 Td ({text}) Tj 0 -45 Td (Another paragraph.) Tj ET"
 annots='/Annots [10 0 R 11 0 R]' if i==0 else ''
 objs+=[f'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 450 720] /Resources << /Font << /F1 3 0 R >> >> {annots} /Contents {5+2*i} 0 R >>',f'<< /Length {len(stream)} >>\nstream\n{stream}\nendstream']
objs+=['<< /Type /Annot /Subtype /Link /Rect [88 665 133 689] /A << /S /URI /URI (https://example.org/help) >> >>','<< /Type /Annot /Subtype /Link /Rect [185 665 265 689] /Dest [8 0 R /Fit] >>']
data='%PDF-1.6\n'
xref=f'xref\n0 {len(objs)+1}\n0000000000 65535 f \n'
for i,obj in enumerate(objs,1):
 xref+=f'{len(data):010d} 00000 n \n'
 data+=f'{i} 0 obj\n{obj}\nendobj\n'
(root/'A0.pdf').write_bytes((data+xref+f'trailer\n<< /Size {len(objs)+1} /Root 1 0 R >>\nstartxref\n{len(data)}\n%%EOF\n').encode())