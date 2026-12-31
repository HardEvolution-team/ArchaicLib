"""Exports UI trees of a Unity prefab for modern.client.UnityCanvas: rects, images, sliders, texts, one atlas.

unity_ui.py <guid map json> <assets dir> <prefab> <out prefix> <font ttf> <font asset> key=Root[#n]... [+Sprite...]
Root is the name of a game object, #n picks the n-th one with that name; +Sprite adds a sprite that no node uses yet.
"""
import json,re,sys
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont

FORCED=[a[1:] for a in sys.argv if a.startswith('!')]  # !Node: export its graphics although a script enables them later
def main(guids,assets,prefab,out,ttf,fontasset,*args):
    guid=json.load(open(guids));assets=Path(assets)
    base=lambda g:Path(str(guid.get(g))).name
    text=(assets/prefab).read_text('utf8')
    objects={m[1]:(m[2],m[3]) for m in re.finditer(r'--- !u!\d+ &(-?\d+)[^\n]*\n(\w+):\n(.*?)(?=\n--- |\Z)',text,re.S)}
    one=lambda b,k,d=None:(lambda m:m[1].strip() if m else d)(re.search(r'\n  '+k+r': ([^\n]*)','\n'+b))
    nums=lambda b,k:[float(x) for x in re.findall(r'[xyzwrgba]: (-?[\d.]+(?:[eE][-+]?\d+)?)',one(b,k,''))]
    ref=lambda b,k:(lambda m:m[1] if m and m[1]!='0' else None)(re.search(r'fileID: (-?\d+)',one(b,k,'') or ''))
    names={i:one(b,'m_Name','') for i,(k,b) in objects.items() if k=='GameObject'}
    parts={}
    for i,(k,b) in objects.items():
        g=ref(b,'m_GameObject')
        if g:parts.setdefault(g,[]).append((k,b))
    pictures={}
    def picture(sprite):
        """A picture of the atlas with its slices, in units of the canvas."""
        if sprite not in pictures:
            a=(assets/(sprite+'.asset')).read_text('utf8')
            # the first m_Rect belongs to the sprite, not to its render data
            r=re.search(r'm_Rect:\s+serializedVersion: \d+\s+x: (\S+)\s+y: (\S+)\s+width: (\S+)\s+height: (\S+)',a)
            x,y,w,h=map(float,r.groups())
            tex=re.search(r'texture: \{fileID: -?\d+, guid: (\w+)',a)
            im=Image.open(assets/base(tex[1])).convert('RGBA')
            im=im.crop((round(x),round(im.height-y-h),round(x+w),round(im.height-y)))
            # black line art gets its colour from the material in the game: keep the shape, let the image tint it
            solid=[p for p in im.getdata() if p[3]>127]
            if solid and max(max(p[:3]) for p in solid)<40:
                alpha=im.getchannel('A');im=Image.new('RGBA',im.size,'white');im.putalpha(alpha);print('tinted',sprite)
            pictures[sprite]=(im,[w,h],nums('\n'+a,'m_Border') or [0]*4,float(one(a,'m_PixelsToUnits','100')))
        return sprite
    index={};nodes=[]
    def walk(tid):
        k,b=objects[tid];g=ref(b,'m_GameObject');n={'name':names[g]}
        index[tid]=len(nodes);nodes.append(n)
        if one(objects[g][1],'m_IsActive')=='0':n['off']=1
        n['rect']=[*nums(b,'m_AnchorMin'),*nums(b,'m_AnchorMax'),*nums(b,'m_AnchoredPosition'),*nums(b,'m_SizeDelta'),*nums(b,'m_Pivot')]
        n['z']=nums(b,'m_LocalPosition')[2]
        n['scale']=nums(b,'m_LocalScale');n['rot']=nums(b,'m_LocalRotation')
        for ck,cb in parts[g]:
            if ck!='MonoBehaviour' or one(cb,'m_Enabled')=='0' and n['name'] not in FORCED:continue
            if '\n  m_FillAmount:' in cb:
                s=re.search(r'guid: (\w+)',one(cb,'m_Sprite',''));name=base(s[1])[:-6] if s and guid.get(s[1]) else None
                n['image']={'sprite':picture(name) if name and (assets/(name+'.asset')).exists() else None,'color':nums(cb,'m_Color'),
                    'type':int(one(cb,'m_Type')),'fill':float(one(cb,'m_FillAmount')),'method':int(one(cb,'m_FillMethod')),'origin':int(one(cb,'m_FillOrigin')),
                    'clockwise':int(one(cb,'m_FillClockwise')),'aspect':int(one(cb,'m_PreserveAspect')),'density':float(one(cb,'m_PixelsPerUnitMultiplier','1'))}
            elif '\n  m_UVRect:' in cb:n['image']={'sprite':None,'color':nums(cb,'m_Color'),'type':0,'fill':1,'method':0,'origin':0,'clockwise':1,'aspect':0,'density':1}
            elif '\n  m_FillRect:' in cb:
                n['slider']={'fill':ref(cb,'m_FillRect'),'dir':int(one(cb,'m_Direction')),'value':(float(one(cb,'m_Value'))-float(one(cb,'m_MinValue')))/((float(one(cb,'m_MaxValue'))-float(one(cb,'m_MinValue'))) or 1)}
            elif '\n  m_fontAsset:' in cb:
                n['text']={'text':json.loads(one(cb,'m_text','')) if one(cb,'m_text','').startswith('"') else one(cb,'m_text','').strip("'"),'size':float(one(cb,'m_fontSize')),
                    'auto':int(one(cb,'m_enableAutoSizing','0')),'max':float(one(cb,'m_fontSizeMax','200')),'color':nums(cb,'m_fontColor'),
                    'h':int(one(cb,'m_HorizontalAlignment')),'v':int(one(cb,'m_VerticalAlignment')),'spacing':float(one(cb,'m_characterSpacing','0')),
                    'line':float(one(cb,'m_lineSpacing','0')),'margin':nums(cb,'m_margin')}
            elif '\n  m_FontData:' in cb:
                f=lambda k,d='0':(re.search(r'\n    '+k+r': (\S+)',cb) or [0,d])[1]
                raw=one(cb,'m_Text','');at=int(f('m_Alignment'))
                n['text']={'text':json.loads(raw) if raw.startswith('"') else raw.strip("'"),'size':float(f('m_FontSize','14')),'auto':int(f('m_BestFit')),'max':float(f('m_MaxSize','200')),
                    'color':nums(cb,'m_Color'),'h':[1,2,4][at%3],'v':[256,512,1024][at//3],'spacing':0,'line':0,'margin':[0,0,0,0]}
        ch=re.search(r'\n  m_Children:(.*?)(?=\n  m_)','\n'+b,re.S)
        n['children']=[walk(c) for c in re.findall(r'fileID: (-?\d+)',ch[1]) if c in objects] if ch else []
        return index[tid]
    roots={}
    transforms={ref(b,'m_GameObject'):i for i,(k,b) in objects.items() if k=='RectTransform'}
    for a in args:
        if a[0]=='+':picture(a[1:]);continue
        key,root=a.split('=',1);root,_,nth=root.partition('#')
        found=[transforms[g] for g,n in names.items() if n==root and g in transforms]
        roots[key]=walk(found[int(nth or 0)])
    for n in nodes:
        if 'slider' in n:n['slider']['fill']=index.get(n['slider']['fill'],-1)
    # one row based atlas, tallest first
    fa=Path(fontasset).read_text('utf8');face=lambda k:float(re.search(k+r': (\S+)',fa)[1])
    point=face('m_PointSize');px=48;font=ImageFont.truetype(ttf,px);advance=float(re.findall(r'm_HorizontalAdvance: (\S+)',fa)[0])/point
    ascent,_=font.getmetrics();cells=[]
    for c in range(33,127):
        im=Image.new('RGBA',(px,px+16),(255,255,255,0));mask=Image.new('L',im.size);ImageDraw.Draw(mask).text((4,8+ascent),chr(c),font=font,anchor='ls',fill=255);im.putalpha(mask)
        cells.append(('#'+str(c),im))
    items=[('white',Image.new('RGBA',(4,4),'white')),*cells]
    for k,(im,size,border,ppu) in pictures.items():
        big=max(im.size)
        items.append((k,im.resize((max(1,im.width*512//big),max(1,im.height*512//big)),Image.Resampling.LANCZOS) if big>512 else im))
    width=2048;place={};x=y=row=0
    for k,im in sorted(items,key=lambda i:-i[1].height):
        if x+im.width+2>width:x=0;y+=row+2;row=0
        place[k]=(x,y,im);x+=im.width+2;row=max(row,im.height)
    height=64
    while height<y+row:height*=2
    atlas=Image.new('RGBA',(width,height),(255,255,255,0))
    for x,y,im in place.values():atlas.paste(im,(x,y))
    atlas.save(out+'.png')
    sprites={k:{'at':[v[0],v[1],v[2].width,v[2].height],**({'size':pictures[k][1],'border':pictures[k][2],'ppu':pictures[k][3]} if k in pictures else {})} for k,v in place.items()}
    json.dump({'atlas':[width,height],'font':{'px':px,'pad':[4,8],'ascent':ascent/px,'advance':advance,'line':face('m_LineHeight')/point,'top':face('m_AscentLine')/point,
        'cap':face('m_CapLine')/point,'mean':face('m_MeanLine')/point,'bottom':face('m_DescentLine')/point},'sprites':sprites,'roots':roots,'nodes':nodes},open(out+'.json','w'),separators=(',',':'))
    print(len(nodes),'nodes',len(pictures),'sprites',atlas.size)
if __name__=='__main__':main(*[a for a in sys.argv[1:] if not a.startswith('!')])
