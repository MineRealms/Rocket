"""Inspect and capture the isolated launch-complex client without modifying flight state."""
import json
import sys

from launch_complex_suite import capture, client, operate


def status():
    return client('''
var j=new com.google.gson.JsonObject();
j.addProperty("audio",cn.minerealms.ImmersiveAstra.client.rocket.RocketAudio.status());
var af=cn.minerealms.ImmersiveAstra.client.rocket.RocketAudio.class.getDeclaredField("LOOPS");af.setAccessible(true);
var loops=(java.util.Map<?,?>)af.get(null);int active=0;for(Object id:loops.keySet())if(c.getSoundManager().isActive((net.minecraft.client.resources.sounds.SoundInstance)loops.get(id)))active++;
j.addProperty("activeAudio",active);
var cf=Class.forName("cn.minerealms.ImmersiveAstra.client.rocket.NativeLaunchRenderer").getDeclaredField("SCENES");cf.setAccessible(true);
var scenes=(java.util.Map<?,?>)cf.get(null);int ready=0,pending=0,failed=0;
var details=new com.google.gson.JsonArray();
for(var name:scenes.keySet()) {
 var scene=(cn.minerealms.assimploader.model.AssimpScene)scenes.get(name);
 var names=new java.util.HashSet<String>();
 for(var mesh:scene.getMeshes()){
  var material=cn.minerealms.assimploader.render.ModelTextureCache.material(scene,mesh);
  if(material==null||!names.add(material.getName()))continue;
  var state=cn.minerealms.assimploader.render.ModelTextureCache.status(scene,material);
  if(state.ready())ready++;else pending++;if(state.failed())failed++;
  if(!state.ready())details.add(name+":"+material.getName()+":"+state);
 }
}
j.addProperty("scenes",scenes.keySet().stream().count());j.addProperty("texturesReady",ready);j.addProperty("texturesPending",pending);j.addProperty("texturesFailed",failed);j.add("pending",details);
var cache=cn.minerealms.assimploader.render.ModelTextureCache.class.getDeclaredField("residentBytes");cache.setAccessible(true);j.addProperty("residentMiB",cache.getLong(null)/1048576.0);
reply.complete(j.toString());
''')


if __name__ == '__main__':
    action=sys.argv[1] if len(sys.argv)>1 else 'status'
    if action=='view':
        operate('view')
        client('c.setScreen(null);c.options.hideGui=true;reply.complete("clean overview");')
    if action=='status':
        print(json.dumps(status(),indent=2))
    elif action.startswith('capture:'):
        print(capture('v2-'+action.split(':',1)[1]))
