package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.minecraft.core.registries.BuiltInRegistries;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Small opt-in roster. Items live only on their carrier, never in the team directory. */
@net.neoforged.fml.common.EventBusSubscriber(modid="bandfolk")
final class Response {
    static final String KEY="BandfolkResponse";
    static final List<String> SLOTS=List.of("Cell","Supply","Suit","Tape","Stock");
    private Response() {}

    static boolean gt() { return ModList.get().isLoaded("gtceu"); }

    @SubscribeEvent public static void recipesReloaded(net.neoforged.neoforge.event.OnDatapackSyncEvent event) {
        if (event.getPlayer()==null && gt()) ProcessPlanner.invalidate();
    }

    static String bind(ServerPlayer player,Band band,String key,BlockHitResult hit) {
        ServerLevel level=player.serverLevel();
        var book=band.workOrder;
        var pos=hit.getBlockPos();
        if (!level.hasChunkAt(pos) || !level.mayInteract(player,pos) || !CrewSpace.mayUse(level,pos,band.commander))
            return "设备或区域未授权";
        if (key.startsWith("流体交付罐")) {
            if (book.getCompound("Job").getBoolean("Active")) return "开工后不能更换储罐";
            if (!gt() || !FluidDelivery.permitted(level,pos,hit.getDirection(),band.commander))
                return "请对准本队有权使用的格雷储液罐或桶的流体面";
        } else if (key.startsWith("机器")) {
            if (book.getCompound("Job").getBoolean("Active")) return "开工后不能更换候选机器";
            if (!gt() || !GridPlan.supports(level,pos) || !FactoryGT.allowed(level,pos,band.commander))
                return "请指向获授权的格雷单方块机器或电力多方块控制器";
        } else if (StationWatch.STATIONS.contains(key)) {
            if (!CrewSpace.call("read",level,pos,player,band.commander).getBoolean("Known"))
                return "请指向队长拥有的基地供氧设备";
        } else if (!safe(level,pos.above(),null) || !level.isEmptyBlock(pos.above()) || !level.isEmptyBlock(pos.above(2))
                || !level.getBlockState(pos).isFaceSturdy(level,pos,Direction.UP)) return "请指定有空气、温度适宜且可以站立的避难点";
        for (var group:BandData.get(level).bands()) {
            if (group!=band && PlanetSupply.claimed(group,level,pos)) return "其他基地已登记";
            for (var name:CrewOrders.SITES) {
                var other=group.workOrder.getCompound(name);
                if (CrewOrders.samePlace(other,level,pos) && (group!=band
                        || (key.startsWith("机器") || key.startsWith("流体交付罐") || StationWatch.STATIONS.contains(key) && StationWatch.STATIONS.contains(name)) && !key.equals(name)))
                    return "该工位已登记";
            }
        }
        CrewOrders.bind(book,key,level,pos,hit.getDirection());
        book.getCompound(key).putUUID("Issuer",player.getUUID());
        if (key.equals("值守站")) {
            book.remove("Outage");
            book.remove("ChargingStation");
            book.getCompound("ResponseLog").remove("Sample");
            book.getCompound("ResponseLog").remove("Pressure");
        }
        BandData.get(level).setDirty();
        return "已登记"+key+" "+pos.toShortString();
    }

    static String register(ServerPlayer player,Band band,boolean join,int amount) {
        var eye=player.getEyePosition();
        var ray=player.getViewVector(1).scale(4);
        var hit=ProjectileUtil.getEntityHitResult(player,eye,eye.add(ray),player.getBoundingBox().expandTowards(ray).inflate(1),
                e -> e instanceof PathfinderMob && e.isAlive() && player.hasLineOfSight(e),16);
        if (hit==null || !(hit.getEntity() instanceof PathfinderMob mob)) return "请对准附近的受雇队员或友善外星居民";
        return enlist(player,band,mob,join,amount);
    }

    static String enlist(ServerPlayer player,Band band,PathfinderMob mob,boolean join) {
        return enlist(player,band,mob,join,0);
    }

    static String enlist(ServerPlayer player,Band band,PathfinderMob mob,boolean join,int count) {
        ServerLevel level=player.serverLevel();
        if (!band.canManage(player.getUUID()) || mob.level()!=level || player.distanceToSqr(mob)>16
                || !player.hasLineOfSight(mob)) return "互助需要本人在场且有管理权";
        var data=mob.getPersistentData();
        var kit=data.getCompound(KEY);
        var board=band.workOrder.getCompound("Responders");
        String id=mob.getStringUUID();
        if (kit.hasUUID("Team") && !band.commander.equals(kit.getUUID("Team"))) return "已有其他队伍的互助物资";
        if (!join) {
            if (!kit.hasUUID("Team")) return "未登记互助";
            data.remove(KEY);
            board.remove(id);
            for (String key:SLOTS) {
                var stack=NeoCivilCompat.item(kit.getCompound(key));
                if (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack);
            }
            BandData.get(level).setDirty();
            return "已退出互助，归还剩余实物";
        }
        if (!willing(level,mob,band)) return "对方忙碌、未获授权或不愿参与互助";
        if (!board.contains(id) && board.size()>=12) return "每队最多登记 12 位互助成员";
        ItemStack held=player.getMainHandItem();
        if (count>0 && (!WorkshopRecipes.plain(held) || count>held.getCount() || count>64))
            return "请手持足量普通协作或格雷加工原料，每次最多一组";
        String slot=count>0 ? "Stock" : gt() && EmergencyDrum.empty(held) ? "Supply" : slot(held);
        if (!held.isEmpty() && slot==null) return "空手登记，或提供可放电电池、流体容器、普通空桶、充足的宇航服、维护胶带";
        if (slot!=null) {
            if (kit.contains(slot)) return "同类物资仍在身上，请先收回互助";
            kit.put(slot,held.split(Math.max(1,count)).save(NeoCivilCompat.REGISTRIES));
            player.getInventory().setChanged();
        }
        kit.putUUID("Team",band.commander);
        kit.putUUID("Issuer",player.getUUID());
        data.put(KEY,kit);
        board.putUUID(id,mob.getUUID());
        band.workOrder.put("Responders",board);
        BandData.get(level).setDirty();
        return mob.getName().getString()+" 已参与互助，携带 "+SLOTS.stream().filter(kit::contains)
                .map(k -> NeoCivilCompat.item(kit.getCompound(k)).getHoverName().getString()).toList();
    }

    static boolean suit(ItemStack item) {
        var id=BuiltInRegistries.ITEM.getKey(item.getItem());
        return id!=null && id.toString().equals("immersiveastra:hv_eva_kit");
    }

    static String slot(ItemStack item) {
        if (item.isEmpty()) return null;
        if (suit(item) && NeoCivilCompat.hasData(item) && NeoCivilCompat.data(item).getLong("EvaEnergyEU")>=512L*120
                && NeoCivilCompat.data(item).getInt("UsedSeconds")<=1680) return "Suit";
        if (gt() && CrewOrder.same(item,FactoryGT.tape())) return "Tape";
        if (FluidUtil.getFluidContained(item.copyWithCount(1)).isPresent()) return "Supply";
        if (gt() && GridPower.available(item)>0) return "Cell";
        var cell=item.getCapability(Capabilities.EnergyStorage.ITEM);
        return cell!=null && cell.canExtract() && cell.extractEnergy(1,true)>0 ? "Cell" : null;
    }

    static boolean ready(CompoundTag kit,String key) {
        if (!kit.contains(key)) return false;
        var item=NeoCivilCompat.item(kit.getCompound(key));
        return key.equals("Stock") ? !item.isEmpty() : key.equals(slot(item));
    }

    static boolean willing(ServerLevel level,PathfinderMob mob,Band band) {
        if (!mob.isAlive() || mob.isNoAi() || mob.isSleeping() || mob.isPassenger() || mob.isLeashed()
                || mob.getTarget()!=null || mob.isBaby()) return false;
        if (mob instanceof HandEntity h)
            return band.commander.equals(h.commander()) && band.hands.containsKey(h.getUUID())
                    && band.effectiveOrder(h.getUUID())==BandData.Order.WORK && !h.isTrading();
        return CrewSpace.call("volunteer",level,mob.blockPosition(),mob,band.commander).getBoolean("Ok");
    }

    static boolean safe(ServerLevel level,BlockPos pos,PathfinderMob mob) {
        return level.hasChunkAt(pos) && (!ModList.get().isLoaded("immersiveastra")
                || CrewSpace.call("hazard",level,pos,mob,null).getBoolean("Safe"));
    }

    static boolean onDuty(PathfinderMob mob) {
        return mob.getPersistentData().contains(KEY) && mob.getPersistentData().getCompound(KEY).getLong("Until")>mob.level().getGameTime();
    }

    @SubscribeEvent public static void drop(LivingDropsEvent event) {
        var mob=event.getEntity();
        if (!(mob.level() instanceof ServerLevel level) || !mob.getPersistentData().contains(KEY)) return;
        var kit=mob.getPersistentData().getCompound(KEY);
        mob.getPersistentData().remove(KEY);
        for (String key:SLOTS) {
            var stack=NeoCivilCompat.item(kit.getCompound(key));
            if (!stack.isEmpty()) event.getDrops().add(new ItemEntity(level,mob.getX(),mob.getY(),mob.getZ(),stack));
        }
        if (kit.hasUUID("Team")) {
            var data=BandData.get(level);
            var team=data.owned(kit.getUUID("Team"));
            if (team!=null) team.workOrder.getCompound("Responders").remove(mob.getStringUUID());
            data.setDirty();
        }
    }

    static String report(CompoundTag book) {
        if (!book.contains("Responders")) return "";
        var stats=book.getCompound("ResponseLog");
        return "\n互助 "+book.getCompound("Responders").size()+" 人 "+stats.getString("Status")
                +"\n累计补电 "+stats.getLong("EU")+" EU / "+stats.getLong("FE")+" FE，补液 "+stats.getInt("Fluid")
                +" mB，储液桶实际分装 "+stats.getLong("DrumMB")+" mB，供氧恢复 "+stats.getInt("Restored")+" 次，救援换装 "+stats.getInt("Rescued")+"，维护 "+stats.getInt("Repairs")+"，协产 "+stats.getInt("Produced")+" 批，接力 "+stats.getInt("Relays")+" 次";
    }

    // Cache only the dimension key. Never keep an entity or a level alive, never load a chunk to find a helper.
    private record Location(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key,long retry) {}
    private static final Map<Band,Map<UUID,Location>> locations=new WeakHashMap<>();

    private static PathfinderMob locate(ServerLevel world,Map<UUID,Location> cache,UUID id) {
        var previous=cache.get(id);
        long now=world.getGameTime();
        var server=world.getServer();
        if (previous!=null) {
            var level=server.getLevel(previous.key);
            if (level!=null && level.getEntity(id) instanceof PathfinderMob mob) return mob;
            if (now<previous.retry) return null;
        }
        for (var level:server.getAllLevels()) {
            if (level.getEntity(id) instanceof PathfinderMob mob) {
                cache.put(id,new Location(level.dimension(),0));
                return mob;
            }
        }
        cache.put(id,new Location(previous==null?world.dimension():previous.key,now+30+Math.floorMod(id.hashCode(),10)));
        return null;
    }

    static void tick(ServerLevel world) {
        var data=BandData.get(world);
        if (gt()) CitySurvey.tick(world);
        for (var band:data.bands()) {
            if (band.workOrder.contains("StockInquiry") && Math.floorMod(world.getGameTime()+band.commander.hashCode(),20)==0)
                StockInquiry.review(world,band);
            if (band.workOrder.contains("Office") && gt()) FactoryOffice.tick(world,band);
            if (!band.workOrder.contains("Responders") && !band.workOrder.getBoolean("AirFirst")) continue;
            if (Math.floorMod(world.getGameTime()+band.commander.hashCode(),5)!=0) {
                if (band.workOrder.contains("Job")) for (var duty:FactoryFleet.jobs(band.workOrder.getCompound("Job")))
                    Watch.sustain(world,band,duty);
                continue;
            }
            var board=band.workOrder.getCompound("Responders");
            if (board.isEmpty() && !band.workOrder.getBoolean("AirFirst")) continue;
            var cache=locations.computeIfAbsent(band,b->new HashMap<>());
            if (cache.size()>board.size()) cache.keySet().removeIf(id->!board.hasUUID(id.toString()));
            var byLevel=new HashMap<ServerLevel,List<PathfinderMob>>();
            for (String name:board.getAllKeys()) {
                if (!board.hasUUID(name)) continue;
                var mob=locate(world,cache,board.getUUID(name));
                if (mob==null || !(mob.level() instanceof ServerLevel level)) continue;
                var kit=mob.getPersistentData().getCompound(KEY);
                if (kit.hasUUID("Team") && band.commander.equals(kit.getUUID("Team"))
                        && kit.hasUUID("Issuer") && band.canManage(kit.getUUID("Issuer")) && willing(level,mob,band))
                    byLevel.computeIfAbsent(level,k->new ArrayList<>()).add(mob);
            }
            AirIncident.unmanned(world,band,byLevel);
            var log=band.workOrder.getCompound("ResponseLog");
            var status=new StringJoiner("  ");
            for (var entry:byLevel.entrySet()) new Watch(entry.getKey(),band,log,entry.getValue(),status).run();
            String message=status.length()==0 ? "待命" : status.toString();
            if (!message.equals(log.getString("Status"))) {
                log.putString("Status",message);
                band.workOrder.put("ResponseLog",log);
                data.setDirty();
            }
        }
    }
}
