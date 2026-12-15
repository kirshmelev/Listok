from zipfile import ZipFile
from io import BytesIO
from PIL import Image,ImageDraw
b=BytesIO()
im=Image.new('RGB',(480,140),'#D5F3E9')
d=ImageDraw.Draw(im)
for i,n in enumerate([20,75,60,90,120,100,110]):
 d.rectangle((15+i*66,135-n,58+i*66,135),fill='#00695b')
im.save(b,format="PNG")
def p(t):
 return '<w:p><w:r><w:t>'+t+'</w:t></w:r></w:p>'
def tr(lst):
 return '<w:tr>'+''.join('<w:tc>'+p(t)+'</w:tc>' for t in lst)+'</w:tr>'
with ZipFile('samples/A1.docx','w') as z:
 z.writestr('word/document.xml','<w:document xmlns:w="urn:test" xmlns:a="urn:img" xmlns:r="urn:id"><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Расписание</w:t></w:r></w:p>'+p('Сводка по станциям за май 2026 года. Значения в таблице приведены в минутах.')+'<w:tbl>'+tr(['Станция','Время','Путь'])+tr(['Центр','12:00','2'])+tr(['Парк','13:30','3'])+'</w:tbl><w:p><w:r><w:drawing><a:docPr descr="График времени"/><a:blip r:embed="pic"/></w:drawing></w:r></w:p>'+p('Следующая остановка. ' * 45)+'<w:p><w:r><w:lastRenderedPageBreak/><w:t>Вторая страница</w:t></w:r></w:p>'+p('Тестовый пример. '*60)+'</w:body></w:document>')
 z.writestr('word/_rels/document.xml.rels','<Relationships><Relationship Id="pic" Target="media/img.png"/></Relationships>')
 z.writestr('word/media/img.png',b.getvalue())
 z.writestr('docProps/app.xml','<Properties><Pages>2</Pages></Properties>')