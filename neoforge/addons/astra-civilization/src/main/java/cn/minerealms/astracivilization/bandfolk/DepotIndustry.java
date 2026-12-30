package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;
import static cn.minerealms.astracivilization.bandfolk.PlanetSupply.pos;

/** Only persisted rule marks can supply a depot. Each worker carries one physical load. */
final class DepotIndustry {
    static final Set<String> MODES=Set.of("采集","采收","生产","扩产");
    private DepotIndustry() {}

    static CompoundTag worker(Band band,HandEntity hand) {
        for (var raw:band.workOrder.getCompound("Office").getList("Rules",10)) {
            var job=((CompoundTag)raw).getCompound("Job");
            var role=job.getCompound("A");
            if (job.getBoolean("Active") && role.hasUUID("Worker") && hand.getUUID().equals(role.getUUID("Worker"))) return job;
        }
        return null;
    }

    static int busy(ListTag rules) {
        int count=0;
        for (var raw:rules) {
            var rule=(CompoundTag)raw;
            if (rule.hasUUID("Worker") || rule.getCompound("Job").getBoolean("Active")) count++;
        }
        return count;
    }

    static void request(FactoryLine work,ItemStack[] variants) {
        for (var raw:work.team.workOrder.getCompound("Office").getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            if (!MODES.contains(rule.getString("Mode")) || rule.getString("Mode").equals("扩产")
                    || !PlanetSupply.allowed(work.team,rule) || rule.getUUID("Id").equals(work.job.getUUID("BaseRule"))
                    || !rule.getCompound("Depot").equals(PlanetSupply.base(work.team,work.l).getCompound("仓库"))) continue;
            var item=CrewOrders.stack(work.l,rule,"Sample");
            if (Arrays.stream(variants).anyMatch(v->FactoryLine.same(v,item))) {
                rule.putBoolean("Refilling",true);
                rule.putString("Note","生产线申请补料");
                return;
            }
        }
    }

    private static boolean ore(BlockState state) {
        var id=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return !state.hasBlockEntity() && (state.is(Blocks.ANCIENT_DEBRIS)
                || state.is(BlockTags.create(net.minecraft.resources.ResourceLocation.parse("c:ores")))
                || id.getNamespace().equals("gtceu") && id.getPath().endsWith("_ore"));
    }

    static String authorize(ServerPlayer player,Band band,CompoundTag base,CompoundTag rule,BlockPos at,ItemStack sample,String[] args) {
        var level=player.serverLevel();
        var home=pos(rule.getCompound("Depot"));
        String mode=rule.getString("Mode");
        if (mode.equals("扩产")) {
            if (!CrewOrders.gt() || !home.equals(at) || !base.contains("Plots") || !PlanetSupply.amount(args[4])
                    || Integer.parseInt(args[4])<1) return "请对准仓库，登记厂址及扩产下限";
            return DepotExpansion.design(rule,sample,args[2],args[3],Integer.parseInt(args[4]));
        }
        if (!PlanetSupply.amount(args[2]) || !PlanetSupply.amount(args[3]) || Integer.parseInt(args[2])<1
                || Integer.parseInt(args[2])>Integer.parseInt(args[3])) return "请设置 1 至 4096 的下限和目标";
        rule.putInt("Min",Integer.parseInt(args[2]));
        rule.putInt("Target",Integer.parseInt(args[3]));
        if (mode.equals("生产")) return at.equals(home)?null:"请对准仓库";
        if (mode.equals("采收")) return PlanetSupply.claimed(level,at) || PlanetSupply.store(level,band,at)==null
                ?"请对准独立的采矿机输出木桶":null;
        var corner=base.getCompound("Survey");
        if (!corner.isEmpty() && !player.getUUID().equals(corner.getUUID("Issuer"))) return "请重新登记采区";
        var first=corner.isEmpty()?at:pos(corner);
        if (Math.abs(first.getX()-at.getX())>7 || Math.abs(first.getY()-at.getY())>7
                || Math.abs(first.getZ()-at.getZ())>7) return "采区长宽高各不超过 8 格";
        var state=level.getBlockState(at);
        if (!ore(state)) return "请对准矿石，手持掉落样品";
        var points=new ListTag();
        for (var p:BlockPos.betweenClosed(first,at)) {
            if (!level.hasChunkAt(p) || !p.closerThan(home,32)) return "采区须在仓库 32 格内且已加载";
            if (!level.getBlockState(p).is(state.getBlock())) continue;
            if (!level.mayInteract(player,p) || !CrewSpace.mayUse(level,p,band.commander)
                    || VillageTerritories.at(level,p)!=null || points.size()>=64) return "矿区未获授权或超过 64 个矿点";
            var point=new CompoundTag();
            point.putLong("At",p.asLong());
            points.add(point);
        }
        rule.put("Seam",points);
        rule.putString("Ore",BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        return null;
    }

    static boolean start(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,Container box,ItemStack item) {
        String mode=rule.getString("Mode");
        int count=FactoryLine.count(box,item);
        if (mode.equals("扩产")) return CrewOrders.gt() && DepotExpansion.step(level,hand,band,rule,box,count);
        if (count>=rule.getInt("Target")) rule.remove("Refilling");
        if (count<rule.getInt("Min")) rule.putBoolean("Refilling",true);
        if (!rule.getBoolean("Refilling") || HandJobs.capacity(box,item)==0) return false;
        if (mode.equals("生产")) return PlanetSupply.produce(level,hand,band,rule,item,rule.getInt("Target"));
        var source=mode.equals("采收")?pos(rule.getCompound("Destination")):pos(rule.getCompound("Depot"));
        var stock=mode.equals("采收")?PlanetSupply.store(level,band,source):box;
        if (stock==null || !CrewSpace.safe(level,source,hand)) return false;
        CompoundTag point=null;
        if (mode.equals("采集")) {
            var seam=rule.getList("Seam",10);
            for (int i=seam.size()-1;i>=0;i--) {
                var candidate=seam.getCompound(i);
                var at=pos(candidate);
                if (!level.hasChunkAt(at) || candidate.getLong("Retry")>level.getGameTime()) continue;
                if (!valid(level,band,rule,at)) {seam.remove(i);continue;}
                if (point==null || hand.distanceToSqr(at.getCenter())<hand.distanceToSqr(pos(point).getCenter())) point=candidate;
            }
            if (point==null) {
                rule.putString("Note",seam.isEmpty()?"矿点耗尽，检查替代货源":"等待矿点恢复");
                return false;
            }
        }
        for (int i=0;i<stock.getContainerSize();i++) {
            var stack=stock.getItem(i);
            if (point==null ? !FactoryLine.same(stack,item) : !stack.is(net.minecraft.tags.ItemTags.PICKAXES)
                    || !stack.isCorrectToolForDrops(level.getBlockState(pos(point)))) continue;
            if (!HandStorage.inReach(level,hand,source)) {hand.walkTo(source,1.05);return true;}
            var taken=stock.removeItem(i,point==null?Math.min(rule.getInt("Target")-count,HandJobs.capacity(box,item)):1);
            stock.setChanged();
            var bag=new CompoundTag();
            bag.putUUID("Id",rule.getUUID("Id"));
            bag.put("Item",taken.save(level.registryAccess()));
            if (point!=null) bag.putLong("Dig",point.getLong("At"));
            hand.getPersistentData().put(PlanetSupply.BAG,bag);
            rule.putUUID("Worker",hand.getUUID());
            return true;
        }
        return false;
    }

    private static boolean valid(ServerLevel level,Band band,CompoundTag rule,BlockPos at) {
        if (!level.hasChunkAt(at)) return false;
        var state=level.getBlockState(at);
        return level.getWorldBorder().isWithinBounds(at) && ore(state)
                && BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString().equals(rule.getString("Ore"))
                && VillageTerritories.at(level,at)==null && CrewSpace.mayUse(level,at,band.commander);
    }

    static void mine(ServerLevel level,HandEntity hand,Band band,CompoundTag rule,Container box,CompoundTag bag,boolean run) {
        var tool=CrewOrders.stack(level,bag,"Item");
        var home=pos(rule.getCompound("Depot"));
        var at=BlockPos.of(bag.getLong("Dig"));
        if (run && !bag.getBoolean("Return") && valid(level,band,rule,at) && CrewSpace.safe(level,at,hand)
                && !hand.blockPosition().below().equals(at) && tool.isCorrectToolForDrops(level.getBlockState(at))) {
            if (!HandStorage.inReach(level,hand,at)) {
                if (!bag.contains("Until")) bag.putLong("Until",level.getGameTime()+200);
                if (level.getGameTime()<bag.getLong("Until")) {hand.walkTo(at,1.05);return;}
            } else {
                var state=level.getBlockState(at);
                int work=bag.getInt("Work")+5;
                bag.putInt("Work",work);
                int duration=state.is(BlockTags.NEEDS_DIAMOND_TOOL)?160:state.is(BlockTags.NEEDS_IRON_TOOL)?80:40;
                if (work<duration) return;
                var player=level.getServer().getPlayerList().getPlayer(rule.getUUID("Issuer"));
                if (player!=null && level.mayInteract(player,at) && level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                        new net.minecraft.world.phys.AABB(at.above())).isEmpty()
                        && !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level,at,state,player)).isCanceled()) {
                    var drops=Block.getDrops(state,level,at,null,hand,tool);
                    if (level.removeBlock(at,false)) {
                        tool.hurtAndBreak(1,hand,EquipmentSlot.MAINHAND);
                        var cargo=new ListTag();
                        for (var stack:drops) if (!stack.isEmpty()) {
                            var row=new CompoundTag();
                            row.put("Item",stack.save(level.registryAccess()));
                            cargo.add(row);
                        }
                        bag.put("Drops",cargo);
                        if (tool.isEmpty()) bag.remove("Item"); else bag.put("Item",tool.save(level.registryAccess()));
                        rule.getList("Seam",10).removeIf(raw->pos((CompoundTag)raw).equals(at));
                    }
                }
            }
        }
        bag.putBoolean("Return",true);
        if (!CrewSpace.safe(level,home,hand)) return;
        if (!HandStorage.inReach(level,hand,home)) {hand.walkTo(home,1.05);return;}
        var cargo=bag.getList("Drops",10);
        for (int i=cargo.size()-1;i>=0;i--) {
            var row=cargo.getCompound(i);
            var item=CrewOrders.stack(level,row,"Item");
            HandJobs.insert(box,item);
            if (item.isEmpty()) cargo.remove(i); else row.put("Item",item.save(level.registryAccess()));
        }
        box.setChanged();
        if (!cargo.isEmpty()) return;
        HandJobs.insert(box,tool);
        PlanetSupply.save(level,hand,band,rule,bag,tool);
    }
}
