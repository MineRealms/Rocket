"""Extract the live box definitions without loading Forge. Requires JDK 17+."""
from pathlib import Path
import json, re, subprocess, tempfile

ART = Path(__file__).resolve().parent
MAIN = ART.parents[1] / "forge/src/main"
SRC = MAIN / "java/cn/minerealms/ImmersiveAstra"
OUT = MAIN / "resources/assets/immersiveastra/textures/entity"

# A minimal recording builder. Coordinates remain in Minecraft's downward-Y space.
JAVA = """
import java.util.*;
class Dump {
 record CubeDeformation(float amount) {}
 static class CubeListBuilder {
    int u,v; boolean flip;
    ArrayList<String> boxes = new ArrayList<>();
    static CubeListBuilder create(){return new CubeListBuilder();}
    CubeListBuilder texOffs(int u,int v){this.u=u;this.v=v;return this;}
    CubeListBuilder mirror(){return mirror(true);}
    CubeListBuilder mirror(boolean flip){this.flip=flip;return this;}
    CubeListBuilder addBox(float x,float y,float z,float w,float h,float d,CubeDeformation... dil){
        boxes.add(Arrays.toString(new float[]{u,v,x,y,z,w,h,d,dil.length==0?0:dil[0].amount,flip?1:0}));
        return this;
    }
 }
 record PartPose(float[] pose){
    static PartPose ZERO=offset(0,0,0);
    static PartPose offset(float x,float y,float z){return offsetAndRotation(x,y,z,0,0,0);}
    static PartPose offsetAndRotation(float x,float y,float z,float a,float b,float c){
        return new PartPose(new float[]{x,y,z,a,b,c});
    }
 }
 static class PartDefinition {
    List<PartDefinition> children=new ArrayList<>();
    String name="root";
    CubeListBuilder boxes=CubeListBuilder.create();
    PartPose pose=PartPose.ZERO;
    PartDefinition addOrReplaceChild(String name,CubeListBuilder boxes,PartPose pose){
        var p=new PartDefinition();
        p.name=name;p.pose=pose;p.boxes=boxes;
        children.add(p);
        return p;
    }
    public String toString(){
        return "[\\\""+name+"\\\","+Arrays.toString(pose.pose)+","+boxes.boxes+","+children+"]";
    }
 }
 static class MeshDefinition {
    PartDefinition root=new PartDefinition();
    PartDefinition getRoot(){return root;}
 }
 record LayerDefinition(MeshDefinition mesh,int w,int h){
    static LayerDefinition create(MeshDefinition m,int w,int h){return new LayerDefinition(m,w,h);}
    public String toString(){return "["+w+","+h+","+mesh.getRoot()+"]";}
 }
 enum Shape {ENGINEER,PORTER,ICE_FACTOR,VENT_MECHANIC,MENDER,SENTRY,LURKER} enum Wild {MOSSBACK,SKIMMER,STALKER}
 enum Form {CLERK,DRILL,BEETLE,SPIDER}
"""

def source(path):
    return (SRC / (path+'.java')).read_text(encoding='utf8')

def method(src, key):
    i = src.index(key)
    start = src.index('{',i)
    depth = 1
    for j in range(start+1,len(src)):
        depth += (src[j]=='{') - (src[j]=='}')
        if not depth:
            return src[i:j+1]
    raise ValueError(key)

def extract():
    code = JAVA
    calls = {}
    for src, func, key, ids in [
        ('civilization/SiteRenderer','site','Model(Shape shape)',
         'pump_engineer ice_porter ice_factor vent_mechanic seam_mender mirror_sentry fissure_lurker'),
        ('fauna/FaunaRenderer','wild','Model(Shape shape)','mossback redlight_skimmer iceshell_stalker'),
        ('frontier/proxima/ProximaRenderer','prox','Body(boolean upright, String name)',
         'proxima_night_guide proxima_grove_tender proxima_veil_deer proxima_suncrest'),
        ('frontier/mercury/MercuryRenderer','mercury','Body(Form form)',
         'mercury_solar_clerk mercury_drill_walker mercury_drill_walker_serviced mercury_scree_beetle mercury_rift_spider'),
        ('civilization/LunarWardRenderer','ward','Model() {','lunar_ward')]:
        s = source(src)
        body = method(s,key).split('root = LayerDefinition.create(')
        if func=='wild': body[0]=body[0].replace('Shape','Wild')
        code += '\nstatic LayerDefinition '+func+'('+body[0].split('(',1)[1]+'return LayerDefinition.create('+body[1].split('.bakeRoot')[0]+';}\n'
        if func=='site': code+=method(s,'private static PartDefinition part(')
        if func=='mercury': code+=method(s,'private static PartDefinition box(')
        args = {'site': ['Shape.'+k for k in 'ENGINEER PORTER ICE_FACTOR VENT_MECHANIC MENDER SENTRY LURKER'.split()],
                'wild': ['Wild.MOSSBACK','Wild.SKIMMER','Wild.STALKER'],
                'prox':['true,"night_guide"','true,"grove_tender"','false,"veil_deer"','false,"suncrest"'],
                'mercury':['Form.CLERK','Form.DRILL','Form.DRILL','Form.BEETLE','Form.SPIDER'],
                'ward':['']}[func]
        for name,arg in zip(ids.split(),args,strict=True):
            calls[name]=func+'('+arg+')'
    code=code.replace('this.shape = shape;', '').replace('this.form = form;', '').replace('this.upright = upright;', '')
    code=code.replace('petals.length','3').replace('Mth.TWO_PI','(float)(Math.PI*2)')
    code+=method(source('lunar/village/LunarVillagerRenderer'),'static LayerDefinition layer()')
    calls['lunar_villager']='layer()'
    code+=method(source('frontier/mars/RedvaultRenderer'),'static LayerDefinition mesh(boolean bot, boolean eva)')
    for role in 'ceramist grower waymaster brinemaster warden'.split():
        calls['mars_city_'+role]='mesh('+str(role=='warden').lower()+',false)'
    for s in [source('civilization/SiteFaunaMeshes'),source('venus/WellMeshes')]:
        for k in re.findall('static LayerDefinition (\\w+)\\(\\)',s):
            code+=method(s,'static LayerDefinition '+k+'()')
            calls[re.sub('([A-Z])',r'_\1',k).lower()]=k+'()'
    s=source('venus/VenusRenderers')
    code+=method(s,'private static CubeListBuilder wing(')
    for name,src in zip(['sulfur_glider','venus_resident'],s.split('private static MeshDefinition mesh()')[1:],strict=True):
        code+=method('static MeshDefinition '+name+'()'+src,'static MeshDefinition').replace('HumanoidModel.createMesh(CubeDeformation.NONE, 0)','new MeshDefinition()')
        calls[name]='LayerDefinition.create('+name+'(),64,64)'
    for variant,src,key,args in [
        ('temple','venus/TempleRenderer','Rig(boolean oracle)',{'venus_ash_oracle':'true','venus_chime_crawler':'false'}),
        ('corona','frontier/orbit/CoronaRenderer','Body() {',{'corona_jelly':''})]:
        body=re.split(r'root\s*=\s*LayerDefinition.create\(',method(source(src),key))
        header=body[0].split('(',1)[1].replace('this.oracle = oracle;', '').replace('limbs = new ModelPart[oracle ? 4 : 6];','int count = oracle ? 4 : 6;').replace('limbs.length','count')
        header=header.replace('Mth.PI','(float)Math.PI').replace('Mth.sin','(float)Math.sin').replace('Mth.cos','(float)Math.cos')
        code+='static LayerDefinition '+variant+'('+header+'return LayerDefinition.create('+body[1].split('.bakeRoot')[0]+';}'
        for name,arg in args.items():calls[name]=variant+'('+arg+')'
    code+='\npublic static void main(String[] args){\n'
    for name,call in calls.items():
        code+=f'System.out.println("{name} "+{call});\n'
    with tempfile.TemporaryDirectory() as td:
        p=Path(td)/'Dump.java'
        p.write_text(code+'}}\n',encoding='utf8')
        lines=subprocess.check_output(['java','-Dfile.encoding=UTF-8',str(p)],text=True).splitlines()
    data={name:json.loads(payload) for name,payload in (line.split(' ',1) for line in lines)}
    expected={p.stem for p in (ART/'original').glob('*.png')}
    assert set(data)==expected|{'venus_ash_oracle','venus_chime_crawler','corona_jelly'},expected.symmetric_difference(data)
    return data

if __name__=='__main__':
    geometry=extract()
    dest=ART.parents[1]/'.local-cache/p1'
    dest.mkdir(exist_ok=True,parents=True)
    (dest/'geometry.json').write_text(json.dumps(geometry))
    print(len(geometry),'skins exported')
