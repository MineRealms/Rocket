"""Check EVA wearing, paid refills and station supply boundaries through Rosetta.

Run on the disposable GCYR validation world. The player's chest slot is restored.
"""
import json
from pathlib import Path
from flight_runtime_suite import BASE, ROOT, execute
from srg_probe import srg

CHECKS = r'''
java.util.List<String> passed = new java.util.ArrayList<>();
java.util.function.BiConsumer<Boolean,String> check = (ok,name) -> {
    if (!ok) throw new IllegalStateException(name); passed.add(name);
};
net.minecraft.world.item.Item suitItem=cn.minerealms.ImmersiveAstra.lunar.LunarContent.EVA_KIT.get();
net.minecraft.world.item.Item cartridgeItem=cn.minerealms.ImmersiveAstra.lunar.LunarContent.SUPPLY_CARTRIDGE.get();
net.minecraft.world.item.ItemStack suit=new net.minecraft.world.item.ItemStack(suitItem);
check.accept(((net.minecraft.world.item.ArmorItem)suitItem).m_40402_()==net.minecraft.world.entity.EquipmentSlot.CHEST,"chest equipment slot");
check.accept(cn.minerealms.ImmersiveAstra.lunar.LunarEVA.remainingSeconds(suit)==1800,"fresh 1800-second supply");
net.minecraft.world.item.ItemStack before=p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).m_41777_();
try {
    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,net.minecraft.world.item.ItemStack.EMPTY);
    check.accept(!cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(p),"unworn suit does not protect");
    p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,suit);
    check.accept(cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(p),"worn suit protects");
    suit.getOrCreateTag().putInt("UsedSeconds",1800);
    check.accept(!cn.minerealms.ImmersiveAstra.lunar.LunarEVA.protectedEntity(p),"exhausted suit does not protect");
    suit.getOrCreateTag().putInt("UsedSeconds",Integer.MAX_VALUE);
    check.accept(cn.minerealms.ImmersiveAstra.lunar.LunarEVA.remainingSeconds(suit)==0,"oversized saved usage clamps");
} finally { p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,before); }
net.minecraft.world.inventory.AbstractContainerMenu menu=new net.minecraft.world.inventory.AbstractContainerMenu(null,0){
    public net.minecraft.world.item.ItemStack m_7648_(net.minecraft.world.entity.player.Player actor,int slot){return net.minecraft.world.item.ItemStack.EMPTY;}
    public boolean m_6875_(net.minecraft.world.entity.player.Player actor){return true;}
};
net.minecraft.world.inventory.TransientCraftingContainer grid=new net.minecraft.world.inventory.TransientCraftingContainer(menu,2,2);
var recipe=new cn.minerealms.ImmersiveAstra.lunar.EvaRefillRecipe(new net.minecraft.resources.ResourceLocation("immersiveastra:eva_refill"),net.minecraft.world.item.crafting.CraftingBookCategory.EQUIPMENT);
suit.getOrCreateTag().putInt("UsedSeconds",1700);suit.getOrCreateTag().putString("MissionLabel","keep me");
suit.setDamageValue(17);suit.setHoverName(net.minecraft.network.chat.Component.m_237113_("Flight 04"));
suit.enchant(net.minecraft.world.item.enchantment.Enchantments.ALL_DAMAGE_PROTECTION,1);
grid.setItem(0,suit);grid.setItem(1,new net.minecraft.world.item.ItemStack(cartridgeItem,3));
check.accept(recipe.m_5818_(grid,p.level()),"used suit and one cartridge slot match");
var expected=suit.m_41777_();expected.getOrCreateTag().putInt("UsedSeconds",0);
var output=recipe.assemble(grid,p.level().registryAccess());
check.accept(net.minecraft.world.item.ItemStack.m_41728_(expected,output),"refill preserves damage name enchantments and other NBT");
check.accept(suit.getTag().getInt("UsedSeconds")==1700,"craft preview does not mutate source");
check.accept(grid.getItem(1).getCount()==3,"preview does not consume cartridge");
grid.setItem(0,output);check.accept(!recipe.m_5818_(grid,p.level()),"full suit rejects refill");
grid.setItem(0,suit);grid.setItem(2,new net.minecraft.world.item.ItemStack(cartridgeItem));
check.accept(!recipe.m_5818_(grid,p.level()),"extra cartridge slot rejected");
grid.setItem(2,new net.minecraft.world.item.ItemStack(suitItem));
check.accept(!recipe.m_5818_(grid,p.level()),"second suit rejected");
grid.setItem(2,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT));
check.accept(!recipe.m_5818_(grid,p.level()),"unrelated input rejected");
check.accept(s.getRecipeManager().byKey(new net.minecraft.resources.ResourceLocation("immersiveastra:eva_refill")).isPresent(),"refill serializer and datapack loaded");
check.accept(s.getRecipeManager().byKey(new net.minecraft.resources.ResourceLocation("immersiveastra:assembler/lunar/eva_supply_cartridge")).isPresent(),"HV oxygen cartridge recipe loaded");
var supply=cn.minerealms.ImmersiveAstra.station.StationService.class.getDeclaredMethod("supplyCartridge",cn.minerealms.ImmersiveAstra.station.StationData.Station.class,net.minecraft.world.item.ItemStack.class);
supply.setAccessible(true);
var station=new cn.minerealms.ImmersiveAstra.station.StationData.Station();station.status=cn.minerealms.ImmersiveAstra.station.StationData.Status.READY;
var cartridge=new net.minecraft.world.item.ItemStack(cartridgeItem,8);
station.oxygen=17999;station.absorber=17999;
check.accept((Boolean)supply.invoke(null,station,cartridge)&&station.oxygen==18000&&station.absorber==18000&&cartridge.getCount()==7,"dual reserve cap without overflow");
check.accept(!(Boolean)supply.invoke(null,station,cartridge)&&cartridge.getCount()==7,"full station does not consume supply");
station.absorber=0;
check.accept((Boolean)supply.invoke(null,station,cartridge)&&station.oxygen==18000&&station.absorber==1800,"absorber-only shortage refills");
station.oxygen=0;
check.accept((Boolean)supply.invoke(null,station,cartridge)&&station.oxygen==1800&&station.absorber==3600,"oxygen shortage refills independently");
station.status=cn.minerealms.ImmersiveAstra.station.StationData.Status.DAMAGED;
check.accept(!(Boolean)supply.invoke(null,station,cartridge),"damaged station rejects supply");
station.status=cn.minerealms.ImmersiveAstra.station.StationData.Status.READY;station.travel=cn.minerealms.ImmersiveAstra.station.StationData.Travel.TRANSFER_COAST;
check.accept(!(Boolean)supply.invoke(null,station,cartridge),"travelling station rejects manual supply");
com.google.gson.JsonObject result=new com.google.gson.JsonObject();result.addProperty("result","PASS");
result.add("checks",new com.google.gson.Gson().toJsonTree(passed));return result.toString();
'''


def main():
    report = execute(srg(BASE + CHECKS))
    output = ROOT / ".local-cache/validation/equipment-runtime.json"
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
