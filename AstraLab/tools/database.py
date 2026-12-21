"""Compile the shared item registry. Output contains no personal data or saved sessions."""
from pathlib import Path
import os,json,subprocess as sp,tempfile,re,shutil
base=Path(__file__).resolve().parents[1]
repo=Path(os.environ.get('ROCKET_SOURCE',base.parent)).resolve()
src=repo/'common/src/main/java/cn/minerealms/ImmersiveAstra'
cache=Path(os.environ.get('GRADLE_USER_HOME',Path.home()/'.gradle'))
jdk=Path(os.environ.get('ASTRA_LAB_JDK') or next((cache/'jdks').glob('*-17-*')))/'bin'
with tempfile.TemporaryDirectory() as tmp:
    sp.run([jdk/'javac','-encoding','UTF-8','-d',tmp,*(src/(x+'.java') for x in ['catalog/CatalogPage','catalog/ItemCatalog','station/StationMaterials','station/StationBayId','planetary/PlanetSeries']),base/'tools/Catalog.java'],check=True)
    rows=sp.check_output([jdk/'java','-cp',tmp,'Catalog']).decode().splitlines()
lang={}
icons={}
for mod in ['common','forge']:
    res=repo/mod/'src/main/resources/assets'
    for fn in res.glob('*/lang/*zh_cn.json'):
        lang.update(json.loads(fn.read_text(encoding='utf-8-sig')))
    for kind in ('block','item'):
        for f in (res/'immersiveastra/textures'/kind).rglob('*.png'):
            if f.stat().st_size<=18000 and not f.stem.endswith(('_s','_n')):
                icons[f.stem]=f
req=dict(BASE='基础',INDUSTRIAL='GTCEu',PLANETS='GCYR',AE='AE2 + GTCEu',THAUM='神秘时代 + GTCEu',ASTRAL='星辉魔法 + GTCEu',ALFHEIM='神秘、星辉、植物、Pollution、GTCEu')
data=[]
for row in rows:
    page,key,depends=row.split()
    name=next((lang[f'{k}.immersiveastra.{key}'] for k in ('item','block') if f'{k}.immersiveastra.{key}' in lang),'')
    texture=icons.get(key)
    local=''
    if texture:
        local='assets/items/'+key+'.png'
        (base/local).parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(texture,base/local)
    data.append([lang.get(page,page),key,name,req[depends],local])
print('Catalog',len(data),'named',sum(bool(d[2]) for d in data),'direct texture hints',sum(bool(d[4]) for d in data))
print('Pages',list(dict.fromkeys(d[0] for d in data)))
print('Untranslated',[d[1] for d in data if not d[2]][:8])
rev=sp.check_output(['git','-C',repo,'rev-parse','HEAD'],text=True).strip()
gallery=repo/'docs/gallery/game'
for rel in ['orbit/05-station-cylindrical-master-view.png','flight/07-overview.png','ground/07-telemetry-flat-exterior.png','moon-mars/14-03-martian-surface.png','arcane/02-rocketflow-gate-open.png','venus/05-venus-prism.png','../../images/vessel-dock/hero.png']:
    target=base/'assets/gallery'/Path(rel).name
    target.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(gallery/rel,target)
workflow=(src/'workflow/WorkflowNodes.java').read_text(encoding='utf-8')
nodes={}
def fields(s):
    return dict(pair.split(':',1) for pair in s.split(',') if pair)
for call in re.findall(r'define\(("[^;]+?)\);',workflow,re.S):
    key,section,capability,kind,ins,outs,params,defaults=re.findall('"([^"]*)"',call)
    nodes[key]=[lang.get('immersiveastra.workflow.node.'+key,key),fields(ins),fields(outs),fields(params),defaults,section]
assert len(nodes)==workflow.count('define("') and len(nodes)>30
print(len(nodes),'workflow node types')
payload={'revision':rev[:8],'commit':rev,'items':data,'nodes':nodes}
(base/'assets/catalog.js').write_text('window.CATALOG='+json.dumps(payload,ensure_ascii=False,separators=(',',':'))+';\n',encoding='utf-8')
