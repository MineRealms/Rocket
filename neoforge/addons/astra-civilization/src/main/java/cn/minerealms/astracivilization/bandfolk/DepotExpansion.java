package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.block.PipeBlock;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.gregtechceu.gtceu.api.recipe.ingredient.IntCircuitIngredient;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.EventHooks;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** The blueprint names blocks only. Every installed cell must come from the warehouse. */
final class DepotExpansion {
    private DepotExpansion() {}

    static String design(CompoundTag rule,ItemStack product,String name,String tier,int threshold) {
        String path=BuiltInRegistries.ITEM.getKey(product.getItem()).getPath();
        if (name.equals("自动")) {
            if (path.contains("wire")) name="拉丝线";
            else if (path.contains("plate")) name="压板线";
            else if (path.endsWith("_block")) name="压缩线";
            else if (path.endsWith("_ingot")) name="粉碎冶炼线";
        }
        tier=tier.toLowerCase(Locale.ROOT);
        var machines=switch (name) {
            case "拉丝线" -> List.of("wiremill");
            case "压板线" -> List.of("bender");
            case "压缩线" -> List.of("compressor");
            case "粉碎冶炼线" -> List.of("macerator","electric_furnace");
            case "元件技术线" -> List.of("lathe","bender","wiremill","assembler","circuit_assembler");
            default -> List.<String>of();
        };
        String metal=switch (tier) {
            case "lv" -> "tin";
            case "mv" -> "copper";
            case "hv" -> "gold";
            default -> "";
        };
        if (machines.isEmpty() || metal.isEmpty()) return "请指定线名及 LV、MV 或 HV";
        var plan=new ListTag();
        String cable=metal+(machines.size()==5?"_octal_cable":"_double_cable");
        for (int i=machines.size()-1;i>=0;i--) {
            if (!cell(plan,tier+"_"+machines.get(i),i,0)) return "缺少格雷设备";
        }
        for (int i=0;i<machines.size();i++) if (!cell(plan,cable,i,-1)) return "缺少格雷线缆";
        rule.put("Modules",plan);
        rule.putInt("Target",plan.size());
        rule.putString("Blueprint",name);
        rule.putInt("Threshold",threshold);
        return null;
    }

    private static boolean cell(ListTag plan,String id,int x,int z) {
        var key=ResourceLocation.parse("gtceu:"+id);
        if (!BuiltInRegistries.BLOCK.containsKey(key) || BuiltInRegistries.BLOCK.get(key).asItem()==net.minecraft.world.item.Items.AIR) return false;
        var row=new CompoundTag();
        row.putString("Block",key.toString());
        row.putLong("Offset",new BlockPos(x,0,z).asLong());
        plan.add(row);
        return true;
    }

    private static Block block(CompoundTag cell) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(cell.getString("Block")));
    }

    private static boolean clear(ServerLevel level,Band band,BlockPos at) {
        return level.hasChunkAt(at) && level.getWorldBorder().isWithinBounds(at) && level.isEmptyBlock(at)
                && level.getFluidState(at).isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP)
                && VillageTerritories.at(level,at)==null && CrewSpace.mayUse(level,at,band.commander);
    }

    static boolean step(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,Container box,int stock) {
        var town=PlanetSupply.town(band.workOrder.getCompound("Office"),rule.getCompound("Depot"));
        if (town!=null && !town.getBoolean("Done")) return false;
        var plan=rule.getList("Modules",10);
        int index=rule.getInt("Placed");
        if (index>=plan.size() || index==0 && stock-PlanetSupply.keep(level,band,CrewOrders.stack(level,rule,"Sample"))>=rule.getInt("Threshold")) return false;
        var issuer=level.getServer().getPlayerList().getPlayer(rule.getUUID("Issuer"));
        return step(level,hand,band,rule,box,stock,issuer);
    }

    static boolean step(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,Container box,int stock,net.minecraft.server.level.ServerPlayer issuer) {
        if (issuer==null || !issuer.getUUID().equals(rule.getUUID("Issuer")) || issuer.level()!=level) return false;
        var base=PlanetSupply.base(band,level);
        var plan=rule.getList("Modules",10);
        int index=rule.getInt("Placed");
        if (!rule.contains("Center")) {
            int slots=0;
            for (var key:CrewOrders.MACHINES) if (!base.contains(key)) slots++;
            if (slots<plan.size()/2) return false;
            var cost=new HashMap<Block,Integer>();
            for (var row:plan) cost.merge(block((CompoundTag)row),1,Integer::sum);
            for (var row:cost.entrySet()) if (box.countItem(row.getKey().asItem())<row.getValue()) return false;
            for (var raw:base.getList("Plots",10)) {
                var plot=(CompoundTag)raw;
                if (!band.canManage(plot.getUUID("Issuer"))) continue;
                var center=PlanetSupply.pos(plot).above();
                boolean ok=true;
                for (var row:plan) {
                    var at=center.offset(BlockPos.of(((CompoundTag)row).getLong("Offset")));
                    if (!clear(level,band,at) || !level.mayInteract(issuer,at) || !CrewSpace.safe(level,at,hand)) ok=false;
                }
                if (ok) {
                    rule.putLong("Center",center.asLong());
                    rule.putUUID("PlotIssuer",plot.getUUID("Issuer"));
                    break;
                }
            }
        }
        if (!rule.contains("Center") || !band.canManage(rule.getUUID("PlotIssuer"))) return false;
        var cell=plan.getCompound(index);
        var at=BlockPos.of(rule.getLong("Center")).offset(BlockPos.of(cell.getLong("Offset")));
        var block=block(cell);
        if (!clear(level,band,at) || !level.mayInteract(issuer,at) || !CrewSpace.safe(level,at,hand)) return false;
        var home=PlanetSupply.pos(rule.getCompound("Depot"));
        if (!HandStorage.inReach(level,hand,home)) {hand.walkTo(home,1.05);return true;}
        for (int i=0;i<box.getContainerSize();i++) {
            var stack=box.getItem(i);
            if (!stack.is(block.asItem()) || !stack.getComponentsPatch().isEmpty()) continue;
            var bag=new CompoundTag();
            bag.putUUID("Id",rule.getUUID("Id"));
            bag.put("Item",box.removeItem(i,1).save(level.registryAccess()));
            box.setChanged();
            hand.getPersistentData().put(PlanetSupply.BAG,bag);
            rule.putUUID("Worker",hand.getUUID());
            return true;
        }
        return false;
    }

    static boolean place(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,ItemStack item) {
        var issuer=level.getServer().getPlayerList().getPlayer(rule.getUUID("Issuer"));
        return place(level,hand,band,rule,item,issuer);
    }

    static boolean place(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,ItemStack item,net.minecraft.server.level.ServerPlayer issuer) {
        var plan=rule.getList("Modules",10);
        int index=rule.getInt("Placed");
        var cell=plan.getCompound(index);
        var at=BlockPos.of(rule.getLong("Center")).offset(BlockPos.of(cell.getLong("Offset")));
        var block=block(cell);
        if (issuer==null || !issuer.getUUID().equals(rule.getUUID("Issuer")) || issuer.level()!=level || !level.mayInteract(issuer,at) || !band.canManage(rule.getUUID("PlotIssuer"))
                || !item.is(block.asItem()) || !clear(level,band,at) || !CrewSpace.safe(level,at,hand)) return false;
        if (!HandStorage.inReach(level,hand,at)) {hand.walkTo(at,1.05);return true;}
        if (!level.isUnobstructed(block.defaultBlockState(),at,CollisionContext.empty())) return false;
        var before=BlockSnapshot.create(level.dimension(),level,at);
        if (!level.setBlockAndUpdate(at,block.defaultBlockState())) return false;
        if (EventHooks.onBlockPlace(hand,before,Direction.UP) || !connect(level,band,rule,at,block,index,plan.size()/2)) {
            before.restore();
            return false;
        }
        item.shrink(1);
        rule.putInt("Placed",index+1);
        rule.putBoolean("Done",index+1==plan.size());
        return true;
    }

    @SuppressWarnings({"rawtypes","unchecked"})
    private static boolean connect(ServerLevel level,Band band,CompoundTag rule,BlockPos at,Block block,int index,int machines) {
        if (index>=machines) {
            if (!(block instanceof PipeBlock pipe) || !(level.getBlockEntity(at) instanceof IPipeNode node)) return false;
            for (var side:List.of(Direction.SOUTH,Direction.WEST)) {
                if (side==Direction.WEST && index==machines) continue;
                if (!node.isConnected(side)) {
                    if (!pipe.canConnect(node,side)) return false;
                    node.setConnection(side,true,false);
                }
                if (!node.isConnected(side)) return false;
            }
            return true;
        }
        var machine=FactoryGT.machine(level,at,band.commander);
        if (machine==null) return false;
        machine.setOwnerUUID(band.commander);
        machine.setFrontFacing(Direction.SOUTH);
        machine.setOutputFacingItems(Direction.EAST);
        machine.setAutoOutputItems(false);
        var name=BuiltInRegistries.BLOCK.getKey(block).getPath();
        if (name.endsWith("_wiremill") || name.endsWith("_bender")) {
            var slot=machine.getCircuitInventory();
            if (slot!=null && slot.getSlots()>0) slot.setStackInSlot(0,IntCircuitIngredient.circuit(1).getItems()[0].copy());
        }
        machine.notifyBlockUpdate();
        var base=PlanetSupply.base(band,level);
        for (var key:CrewOrders.MACHINES) if (!base.contains(key)) {
            CrewOrders.bind(base,key,level,at,Direction.WEST);
            base.getCompound(key).putUUID("Issuer",rule.getUUID("Issuer"));
            return true;
        }
        return false;
    }
}
