import sys
import os; sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from token_looks import *
from PIL import Image, ImageDraw
TEX={'zombie':'zombie_zombie','husk':'zombie_husk','drowned':'zombie_drowned','skeleton':'skeleton_skeleton','stray':'skeleton_stray','bogged':'skeleton_bogged','spider':'spider_spider','creeper':'creeper_creeper'}
OVER={'drowned':'zombie_drowned_outer_layer','stray':'skeleton_stray_overlay','bogged':'skeleton_bogged_overlay'}
def crop(img,x,y,w,h): return img.crop((x,y,x+w,y+h))
def front(base,img,over=None):
    c=Image.new('RGBA',(24,34),(0,0,0,0))
    def put(src,box,at):
        c.alpha_composite(crop(src,*box),at)
    layers=[img]+([over] if over else [])
    for L in layers:
        if base in('zombie','husk','drowned'):
            put(L,(8,8,8,8),(8,0)); put(L,(20,20,8,12),(8,8)); put(L,(44,20,4,12),(4,8)); put(L,(36,52,4,12),(16,8)) if L.size[1]==64 else None
            put(L,(4,20,4,12),(8,20)); put(L,(20,52,4,12),(12,20)) if L.size[1]==64 else None
        elif base in('skeleton','stray','bogged'):
            put(L,(8,8,8,8),(8,0)); put(L,(20,20,8,12),(8,8)); put(L,(42,18,2,12),(6,8)); put(L,(42,18,2,12),(16,8))
            put(L,(2,18,2,12),(9,20)); put(L,(2,18,2,12),(13,20))
        elif base=='creeper':
            put(L,(8,8,8,8),(8,0)); put(L,(20,20,8,12),(8,8)); put(L,(4,20,4,6),(8,20)); put(L,(4,20,4,6),(12,20))
        elif base=='spider':
            put(L,(40,12,8,8),(8,4)); put(L,(12,12,10,12),(7,13))
    return c
def sheet(looks, path, tints=None, cols=7):
    vt=os.environ.get('VANILLA_TEXTURES', 'vanilla-textures') + '/'
    items=list(looks.items())
    S=5; cw=24*S+20; ch=34*S+30
    out=Image.new('RGBA',(cols*cw,((len(items)+cols-1)//cols)*ch),(40,44,52,255)); d=ImageDraw.Draw(out)
    for i,(tid,(base,ops)) in enumerate(items):
        img=Image.open(vt+TEX[base]+'.png').convert('RGBA')
        rec=apply(base,img,ops,tid)
        ov=Image.open(vt+OVER[base]+'.png').convert('RGBA') if base in OVER else None
        if base=='drowned': ov=apply('drowned_outer',ov,ops,tid)
        f=front(base,rec,ov).resize((24*S,34*S),Image.NEAREST)
        x=(i%cols)*cw+10; y=(i//cols)*ch+4
        out.alpha_composite(f,(x,y)); d.text((x,y+34*S+4),tid,fill=(230,230,230,255))
    out.save(path)
if __name__=='__main__':
    sheet(parse(sys.argv[1]),sys.argv[2])
