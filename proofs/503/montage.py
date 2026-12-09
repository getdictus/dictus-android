import sys,os
from PIL import Image, ImageDraw
d=sys.argv[1]; out=sys.argv[2]
cases=[c[:-10] for c in sorted(os.listdir(d)) if c.endswith('-typed.png')]
rows=[]
for c in cases:
    t=Image.open(f'{d}/{c}-typed.png'); s=Image.open(f'{d}/{c}-space.png')
    field_t=t.crop((0,400,1080,560)); bar=t.crop((0,1420,1080,1560)); field_s=s.crop((0,400,1080,560))
    row=Image.new('RGB',(1080*3+40,160),'white')
    row.paste(field_t,(0,0)); row.paste(bar,(1100,10)); row.paste(field_s,(2200,0))
    ImageDraw.Draw(row).text((5,5),c,fill='red')
    rows.append(row)
m=Image.new('RGB',(rows[0].width,160*len(rows)),'white')
for i,r in enumerate(rows): m.paste(r,(0,160*i))
m=m.resize((m.width//3,m.height//3)); m.save(out); print(out,m.size,cases)
