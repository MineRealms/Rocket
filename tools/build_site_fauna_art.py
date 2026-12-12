"""Bake cuboid layers and UV-painted skins for the three planetary encounters."""
from pathlib import Path
from random import Random
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'forge-1.20.1-47.4.29-mdk/src/main'
SKINS = ROOT / 'resources/assets/immersiveastra/textures/entity'
JAVA = ROOT / 'java/cn/minerealms/ImmersiveAstra/civilization/SiteFaunaMeshes.java'
# Each bone has a pivot relative to its parent. Box coordinates start at the upper NW corner.
def bone(name, pivot, *boxes, parent="root"):
    return name, parent, pivot, boxes

def swarm():
    parts = [bone("thorax", (0,20,0), ("shell",-3,-2,-3,6,3,6)),
             bone("tail",(0,20,2),("salt",-3,-2,0,6,3,4),("shell",-2,-1,4,4,2,2),
                  ("salt",-2,-3,1,2,1,2),("salt",1,-3,2,1,1,2)),
             bone("head",(0,20,-3),("carapace",-2,-1,-3,4,2,3),("eye",-2,-1,-4,4,1,1))]
    for side in [-1,1]:
        parts.append(bone("feel"+str(side+1),(side,0,-3),("salt",0,-1,-3,1,1,3),parent="head"))
        for i,z in enumerate([-2,0,2]):
            parts.append(bone(f"leg{i}_{side+1}",(side*2,21,z),
                         ("limb", -3 if side<0 else 0,0,0,3,1,1),
                         ("claw", -4 if side<0 else 3,1,min(0,i-1),1,2,1+abs(i-1))))
    return parts

def beast():
    parts = [bone("body",(0,11,1),("fur",-6,-5,-9,12,10,18),("ruff",-6,-6,-9,12,7,5)),
             bone("head",(0,7,-7),("ruff",-4,-4,-5,8,7,6),("muzzle",-3,0,-8,6,3,4),
                  ("iris",-4,-2,-6,2,1,1),("iris",2,-2,-6,2,1,1),
                  ("fur",-6,-2,-2,2,2,2),("fur",4,-2,-2,2,2,2))]
    for side in [-1,1]:
        parts.append(bone(f"horn{side+1}",(side*3,-3,-1),("horn",-1,-4,0,2,4,2),
                         ("horn",-1,-5,1,2,2,4),parent="head"))
        for i,z in enumerate([-5,7]):
            parts.append(bone(f"leg{i}_{side+1}",(side*4,14,z),("fur",-2,0,-2,4,7,4),
                         ("hoof",-2,7,-3,4,3,5)))
    parts.append(bone("tail",(0,10,9),("ruff",-1,0,0,2,6,3)))
    parts.append(bone("pack",(0,7,1),("leather",-7,-2,-1,14,2,2),
                      ("leather",-7,-2,4,14,2,2),("ice",-9,0,-1,3,6,7),
                      ("ice",6,0,-1,3,6,7),("leather",-9,3,1,3,1,2),("leather",6,3,1,3,1,2)))
    return parts

def guardian():
    parts = [bone("dais",(0,24,0),("basalt",-10,-4,-8,20,4,16),("inlay",-8,-7,-6,16,3,12)),
             bone("spine",(0,16,2),("bronze",-3,-20,-2,6,20,4)),
             bone("core",(0,5,-2),("lens",-4,-4,-4,8,8,8)),
             bone("crown",(0,-5,1),("inlay",-7,-2,-4,14,3,8),("lens",-2,-3,-2,4,1,4))]
    for side in [-1,1]:
        x = -6 if side<0 else 0
        parts.append(bone(f"shield{side+1}",(side,14,-5),("plate",x,-16,-2,6,16,4),
                         ("bronze",x,-18,-1,6,2,3),("inlay",x,-3,-3,6,2,1)))
        parts.append(bone(f"arm{side+1}",(side*8,4,1),("basalt",-2,0,-2,4,12,5),
                         ("bronze",-3,10,-3,6,4,6)))
    return parts

MODELS = {"salt_swarm":swarm(), "ice_pack_beast":beast(), "archive_guardian":guardian()}
# Dark outline, base, highlight and fine marking pigments.
PALETTE = {
 "ice":("527480","8ca9b0","d8e8da","6a919a"),"leather":("392f30","765345","b28b61","503c37"),
 "iris":("392e2d","5a4738","f1ce94","9c714e"),
 "shell":("402d35","985c4c","c78968","613d42"), "salt":("857e80","d6cbb4","fff6d9","afa59f"),
 "carapace":("362f38","845645","d7a781","553a38"),"eye":("344c4b","80d6ad","e4ffb3","447566"),
 "limb":("443036","784c44","b98a69","524047"),"claw":("716461","b8a894","ebddc2","978373"),
 "fur":("493d3a","966f59","c59b72","755341"),"ruff":("776859","c1ab8d","ebd8ae","9a8571"),
 "muzzle":("403b3c","67534c","9a806a","4b4240"),"horn":("645959","b3997d","dcc9a8","877568"),
 "hoof":("37363a","574b49","86776b","474046"),"basalt":("252a3a","474859","777786","383946"),
 "inlay":("4f4849","908579","c5b495","645c5d"),"bronze":("57473e","957754","e0bb79","735d4b"),
 "plate":("353345","726b80","ada0ad","4c485c"),"lens":("54374f","b06460","ffe9a8","edac78")}

def paint_face(im, rect, material, rng):
    x,y,w,h = rect
    a,b,c,d = ['#'+s for s in PALETTE[material]]
    face = Image.new('RGB',(w,h),b)
    draw = ImageDraw.Draw(face)
    for i in range(max(1,w*h//8)):
        u,v=rng.randrange(w),rng.randrange(h)
        draw.line((u,v,u+(material not in ('fur','ruff')),v+(material in ('fur','ruff'))),fill=d)
    if material in ('inlay','bronze','plate','basalt'):
        draw.rectangle((0,0,w-1,h-1),outline=a)
        draw.line((1,0,w-1,0),fill=c)
        if w>=6 and h>=6:
            draw.line((1,h-3,w//2,h-3,w//2,3,w-2,3),fill=c if material!='basalt' else d)
    elif material=='lens':
        for r,col in [(3,a),(2,d),(1,c)]:
            u,v=w//2,h//2
            draw.polygon([(u-r,v),(u,v-r),(u+r,v),(u,v+r)],fill=col)
    elif material in ('fur','ruff','horn'):
        for col in range(1,w,3):
            v=rng.randrange(max(1,h//2))
            draw.line((col,v,col,v+2),fill=c)
        draw.line((0,h-1,w-1,h-1),fill=d)
    elif material=='salt' and w>=3:
        draw.line((0,0,w-1,0),fill=c)
        draw.line((w//2,h-1,w//2+1,max(0,h-2)),fill=d)
    elif material=='shell' and w>=4:
        for i in (1,w-2):
            draw.line((i,0,i,max(0,h-2)),fill=d)
            draw.point((i,0),fill=c)
    elif material in ('eye','iris'):
        draw.point((w//2,0),fill=c)
    else:
        draw.line((0,0,w-1,0),fill=c)
    im.paste(face,(x,y))

def bake(key, parts):
    image=Image.new('RGBA',(128,128))
    uv={}
    u=v=row=0
    lines=[]
    for name,parent,pos,boxes in parts:
        var=name if any(other[1]==name for other in parts) else None
        builder="CubeListBuilder.create()"
        for material,x,y,z,w,h,d in boxes:
            signature=material,w,h,d
            if signature not in uv:
                width,height=2*(w+d),h+d
                if u+width>128:
                    v+=row;u=row=0
                assert v+height<=128,key
                uv[signature]=u,v
                rng=Random(f'{key}-{signature}')
                for ox,oy,fw,fh in [(d,0,w,d),(d+w,0,w,d),(0,d,d,h),(d,d,w,h),(d+w,d,d,h),(2*d+w,d,w,h)]:
                    paint_face(image,(u+ox,v+oy,fw,fh),material,rng)
                u+=width;row=max(row,height)
            uu,vv=uv[signature]
            builder+=f'\n                .texOffs({uu}, {vv}).addBox({x}, {y}, {z}, {w}, {h}, {d})'
        prefix=f'var {var} = ' if var else ''
        lines.append(f'        {prefix}{parent}.addOrReplaceChild("{name}", {builder},\n                PartPose.offset({pos[0]}, {pos[1]}, {pos[2]}));')
    image.save(SKINS/(key+'.png'))
    return '\n'.join(lines)

if __name__=='__main__':
    chart=Image.new('RGBA',(16,16))
    ink=ImageDraw.Draw(chart)
    ink.polygon([(2,3),(12,1),(14,3),(14,12),(4,15),(2,13)],fill='#373445',outline='#827585')
    ink.line([(3,4),(11,2),(13,3)],fill='#e5bc81')
    ink.line([(4,11),(7,7),(11,9),(12,5),(7,7)],fill='#8abfba')
    for x,y in [(4,11),(7,7),(11,9),(12,5)]:
        ink.point((x,y),fill='#fff1bf')
    ink.line([(5,13),(12,11)],fill='#ac896e')
    chart.save(SKINS.parent/'item/archive_chart.png')
    rng = Random('martian hoofprints')
    soil = Image.new('RGB',(16,16),'#96634f')
    ground = ImageDraw.Draw(soil)
    for _ in range(65):
        x,y = rng.randrange(16),rng.randrange(16)
        ground.line((x,y,min(15,x+rng.randrange(2)),y), fill=rng.choice(('#845442','#a47258','#8e5948','#b07e65')))
    soil.save(SKINS.parent/'block/martian_compacted_soil.png')
    for x,y in [(3,3),(9,10)]:
        for shift in (0,3):
            ground.polygon([(x+shift,y),(x+shift+1,y+1),(x+shift+1,y+3),(x+shift,y+4)],fill='#573d35')
            ground.point((x+shift,y+4),fill='#c28a66')
    soil.save(SKINS.parent/'block/martian_hoofprints.png')
    methods=[]
    for key,parts in MODELS.items():
        name=key.split('_')[0]+''.join(s.title() for s in key.split('_')[1:])
        methods.append('    static LayerDefinition '+name+'() {\n        var mesh = new MeshDefinition();\n        var root = mesh.getRoot();\n'+bake(key,parts)+'\n        return LayerDefinition.create(mesh, 128, 128);\n    }')
    JAVA.write_text('package cn.minerealms.ImmersiveAstra.civilization;\n\nimport net.minecraft.client.model.geom.PartPose;\nimport net.minecraft.client.model.geom.builders.*;\n\n// Generated by tools/build_site_fauna_art.py alongside the matching UV atlases.\nfinal class SiteFaunaMeshes {\n    private SiteFaunaMeshes() {}\n\n'+'\n\n'.join(methods)+'\n}\n',encoding='utf8')
