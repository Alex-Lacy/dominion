import colorsys, sys, re, math
from PIL import Image

def jhash(s):
    h=0
    for ch in s: h=(31*h+ord(ch)) & 0xffffffff
    return h if h<2**31 else h-2**32

def group(base, r,g,b):
    h,s,v=colorsys.rgb_to_hsv(r/255,g/255,b/255); h*=360
    if base in('zombie',):
        if s<0.12: return 'dark'
        if 160<=h<=200: return 'shirt'
        if 215<=h<=275: return 'pants'
        return 'skin'
    if base=='husk':
        if s<0.1: return 'dark'
        return 'skin' if v>=0.45 else 'wrap'
    if base=='drowned_outer':
        if 15<=h<=40: return 'cloth'
        if 85<=h<=145 and s>0.4: return 'weed'
        return 'skin'
    if base=='drowned':
        if s>0.5 or v>0.85: return 'glow'
        return 'skin'
    if base=='skeleton':
        return 'bone' if v>=0.45 else 'dark'
    if base=='stray_outer': return 'rags'
    if base=='bogged_outer': return 'moss'
    if base=='stray':
        return 'bone' if v>=0.35 else 'dark'
    if base=='spider':
        if r>2*g and r>40: return 'eyes'
        return 'body'
    if base=='creeper':
        return 'body' if v>=0.15 else 'face'
    return 'body'

def i32(v):
    v&=0xffffffff
    return v-2**32 if v>=2**31 else v

def lum(r,g,b): return 0.299*r+0.587*g+0.114*b
def hexc(c): return (int(c[0:2],16),int(c[2:4],16),int(c[4:6],16))

def apply(base, img, ops, tid):
    img=img.convert('RGBA'); W,H=img.size; px=img.load()
    groups={}
    for y in range(H):
        for x in range(W):
            r,g,b,a=px[x,y]
            if a==0: continue
            groups.setdefault(group(base,r,g,b),[]).append((x,y))
    out=img.copy(); po=out.load()
    for gname,op in ops.get('groups',{}).items():
        pts=groups.get(gname,[])
        if not pts: continue
        Ls=[lum(*px[p][:3]) for p in pts]; lo,hi=min(Ls),max(Ls)
        kind,arg=op
        for p,L in zip(pts,Ls):
            r,g,b,a=px[p]
            if kind=='tint':
                c=hexc(arg); po[p]=(r*c[0]//255,g*c[1]//255,b*c[2]//255,a)
            else:
                stops=[hexc(c) for c in arg.split(',')]
                t=0.5 if hi==lo else (L-lo)/(hi-lo)
                f=t*(len(stops)-1); i=min(int(f),len(stops)-2); u=f-i
                c=tuple(int(math.floor(stops[i][k]+(stops[i+1][k]-stops[i][k])*u+0.5)) for k in range(3))
                po[p]=c+(a,)
    for gname,cols,rows in ops.get('band',[]):
        cs=[hexc(c) for c in cols.split(',')]
        for (x,y) in groups.get(gname,[]):
            c=cs[(y//max(1,rows))%len(cs)]; r,g,b,a=px[x,y]; f=0.7+0.6*lum(r,g,b)/255
            po[x,y]=tuple(min(255,int(math.floor(c[k]*f+0.5))) for k in range(3))+(po[x,y][3],)
    seed=jhash(tid)
    for n,(gname,col,pm,shape) in enumerate(ops.get('speckle',[])):
        c=hexc(col)
        for (x0,y0) in groups.get(gname,[]):
            x,y=x0,y0
            if shape=='streak': y=(y0+(x0*7)%4)//4+100000
            elif shape=='patch': x,y=x0//2,y0//2+200000
            hsh=i32(i32(x*73856093) ^ i32(y*19349663) ^ i32(i32(seed+n*7919)*83492791)) & 0x7fffffff
            hsh=i32((hsh ^ (hsh>>13))*1274126177) & 0x7fffffff
            if hsh%1000 < pm: po[x0,y0]=c+(po[x0,y0][3],)
    unit=W/64
    for (rx,ry,rw,rh,cols) in ops.get('rect',[]):
        stops=[hexc(c) for c in cols.split(',')]
        x0,y0=int(math.floor(rx*unit+0.5)),int(math.floor(ry*unit+0.5)); x1=min(W,x0+int(math.floor(rw*unit+0.5))); y1=min(H,y0+int(math.floor(rh*unit+0.5)))
        pts=[(x,y) for y in range(y0,y1) for x in range(x0,x1) if px[x,y][3]>0]
        if not pts: continue
        Ls=[lum(*px[p][:3]) for p in pts]; lo,hi=min(Ls),max(Ls)
        for p,L in zip(pts,Ls):
            t=0.5 if hi==lo else (L-lo)/(hi-lo)
            f=t*(len(stops)-1); i=min(int(f),len(stops)-2); u=f-i
            po[p]=tuple(int(math.floor(stops[i][k]+(stops[i+1][k]-stops[i][k])*u+0.5)) for k in range(3))+(px[p][3],)
    return out

def parse(path):
    looks={}
    for line in open(path):
        line=line.strip()
        if not line or line.startswith('#'): continue
        f=line.split()
        tid,base=f[1],f[2]
        ops={'groups':{},'speckle':[],'band':[],'rect':[]}
        for kv in f[3:]:
            k,v=kv.split('=',1)
            if k in ('speckle','streak','patch'):
                g,c,pm=v.split(':'); ops['speckle'].append((g,c,int(pm),k))
            elif k=='band':
                g,c,rows=v.split(':'); ops['band'].append((g,c,int(rows)))
            elif k=='rect':
                xywh,c=v.split(':'); ops['rect'].append(tuple(int(q) for q in xywh.split(','))+(c,))
            else:
                kind,arg=v.split(':',1); ops['groups'][k]=(kind,arg)
        looks[tid]=(base,ops)
    return looks
