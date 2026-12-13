var s=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
var l=s.overworld();
var pos=new net.minecraft.core.BlockPos(145,82,101);
l.getChunkAt(pos);
var out=new com.google.gson.JsonObject();
var machineClass=Class.forName("com.gregtechceu.gtceu.api.machine.MetaMachine");
Object machine=null;
for(var m:machineClass.getMethods())if(m.getName().equals("getMachine")&&m.getParameterCount()==2&&m.getParameterTypes()[0].isInstance(l)&&m.getParameterTypes()[1].isInstance(pos))machine=m.invoke(null,l,pos);
out.addProperty("block",l.getBlockState(pos).toString());
out.addProperty("machine",String.valueOf(machine));
if(machine!=null){
 for(String name:java.util.Arrays.asList("getRecipeLogic")){
  try{
   var value=machine.getClass().getMethod(name).invoke(machine);
   out.addProperty(name,String.valueOf(value));
   if(value!=null)for(var m:value.getClass().getMethods())if(m.getParameterCount()==0&&java.util.Arrays.asList("getStatus","getProgress","getMaxProgress","getLastRecipe","getEnergyStored","getInputVoltage","isWorkingEnabled").contains(m.getName())){
    try{out.addProperty(name+"/"+m.getName(),String.valueOf(m.invoke(value)));}catch(Exception ignored){}
   }
  }catch(Exception error){out.addProperty(name+"Error",error.toString());}
 }
}
for(var p:java.util.Arrays.asList(pos.m_6630_(2),pos.m_122029_(),new net.minecraft.core.BlockPos(120,82,99),new net.minecraft.core.BlockPos(110,82,106))){
 var be=l.getBlockEntity(p);var items=new com.google.gson.JsonArray();
 if(be instanceof net.minecraft.world.Container inventory)for(int i=0;i<inventory.m_6643_();i++)if(!inventory.m_8020_(i).m_41619_())items.add(inventory.m_8020_(i).toString());
 out.add(p.m_123344_(),items);
}
return out;
