var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var l=s.overworld();
var namespaces=java.util.Arrays.asList("immersiveastra","bandfolk","astrathief");
var itemIds=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKeys().stream().filter(id->namespaces.contains(id.m_135827_())).sorted(java.util.Comparator.comparing(Object::toString)).toList();
var blockIds=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKeys().stream().filter(id->namespaces.contains(id.m_135827_())).sorted(java.util.Comparator.comparing(Object::toString)).toList();
var frames=l.getEntitiesOfClass(net.minecraft.world.entity.decoration.GlowItemFrame.class,new net.minecraft.world.phys.AABB(-240,77,-80,60,90,95));
var byId=new java.util.HashMap<String,java.util.List<net.minecraft.world.entity.decoration.GlowItemFrame>>();
for(var frame:frames)if(frame.getTags().contains("ia_showcase_catalog")){
 var data=(net.minecraft.nbt.CompoundTag)net.minecraft.world.entity.Entity.class.getMethod("getPersistentData").invoke(frame);
 byId.computeIfAbsent(data.getString("ia_showcase_catalog_id"),key->new java.util.ArrayList<>()).add(frame);
}
var errors=new com.google.gson.JsonArray();
int matched=0,paperLabels=0;
for(int kind=0;kind<2;kind++){
 var ids=kind==0?itemIds:blockIds;
 for(int i=0;i<ids.size();i++){
  var id=ids.get(i);String key=(kind==1?"block:":"")+id;
  net.minecraft.core.BlockPos pos;
  if(kind==0)pos=new net.minecraft.core.BlockPos(-48+2*(i%48),81+(i%144)/48,-39-12*(i/144));
  else pos=new net.minecraft.core.BlockPos(-224+6*(i%24),80,25+6*(i/24));
  var expectedItem=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id);
  if(kind==1&&(expectedItem==null||expectedItem==net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("minecraft","air")))){expectedItem=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("minecraft","paper"));paperLabels++;}
  var matches=byId.remove(key);
  if(matches==null||matches.size()!=1){errors.add(key+": frame count="+(matches==null?0:matches.size()));continue;}
  var frame=matches.get(0);var stack=frame.m_31822_();
  if(stack.m_41720_()!=expectedItem||stack.m_41613_()!=1||!frame.blockPosition().equals(pos)){errors.add(key+": item identity/count/position mismatch");continue;}
  if(kind==1){var blockPos=new net.minecraft.core.BlockPos(-224+6*(i%24),81,24+6*(i/24));if(l.getBlockState(blockPos).m_60734_()!=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(id)){errors.add(key+": missing physical block");continue;}}
  matched++;
 }
}
var out=new com.google.gson.JsonObject();out.addProperty("items",itemIds.size());out.addProperty("blocks",blockIds.size());out.addProperty("matchedIdentityAndPosition",matched);out.addProperty("paperLabels",paperLabels);out.addProperty("unexpectedStableIds",byId.size());out.add("errors",errors);
return out;
