package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcWayfinder;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.neoforged.neoforge.event.EventHooks;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Volunteers can handle adjacent public deliveries, never private withdrawals. */
final class DepotVolunteers {
    private static final String KEY="BandfolkVolunteer";
    private DepotVolunteers() {}

    static String command(ServerPlayer player,Band band,String[] words) {
        var eye=player.getEyePosition();
        var ray=player.getViewVector(1).scale(4);
        var hit=ProjectileUtil.getEntityHitResult(player,eye,eye.add(ray),player.getBoundingBox().expandTowards(ray).inflate(1),
                e->e instanceof PathfinderMob && !(e instanceof HandEntity) && e.isAlive() && player.hasLineOfSight(e),16);
        if (hit==null || !(hit.getEntity() instanceof PathfinderMob mob)) return "请对准附近的友善外星居民";
        var level=player.serverLevel();
        var data=mob.getPersistentData();
        var kit=data.getCompound(KEY);
        var board=band.workOrder.getCompound("Responders");
        String id=mob.getStringUUID();
        if (kit.hasUUID("Team") && !band.commander.equals(kit.getUUID("Team"))) return "已有其他队伍的互助登记";
        if (words.length==2 && words[1].equals("关")) {
            data.remove(KEY);
            board.remove(id);
            BandData.get(level).setDirty();
            return "已退出互助";
        }
        if (words.length!=1 || !player.getMainHandItem().isEmpty()) return "请空手登记互助";
        if (!willing(level,mob,band,mob.blockPosition())) return "对方忙碌、未获授权或不愿参与互助";
        if (!board.contains(id) && board.size()>=12) return "每队最多登记 12 位互助成员";
        kit.putUUID("Team",band.commander);
        kit.putUUID("Issuer",player.getUUID());
        data.put(KEY,kit);
        board.putUUID(id,mob.getUUID());
        band.workOrder.put("Responders",board);
        BandData.get(level).setDirty();
        return mob.getName().getString()+" 已参与互助";
    }

    private static boolean willing(ServerLevel level,PathfinderMob mob,Band band,BlockPos at) {
        return CrewSpace.call("volunteer",level,at,mob,band.commander).getBoolean("Ok");
    }

    private static boolean registered(ServerLevel level,PathfinderMob mob,Band band,BlockPos home) {
        var kit=mob.getPersistentData().getCompound(KEY);
        return mob.isAlive() && home.closerToCenterThan(mob.position(),24)
                && kit.hasUUID("Team") && band.commander.equals(kit.getUUID("Team"))
                && kit.hasUUID("Issuer") && band.canManage(kit.getUUID("Issuer")) && willing(level,mob,band,mob.blockPosition());
    }

    static int count(ServerLevel level,Band band,BlockPos home) {
        var board=band.workOrder.getCompound("Responders");
        int total=0;
        for (var id:board.getAllKeys()) {
            if (board.hasUUID(id) && level.getEntity(board.getUUID(id)) instanceof PathfinderMob mob
                    && registered(level,mob,band,home)) total++;
        }
        return total;
    }

    private static boolean visible(ServerLevel level,PathfinderMob mob,BlockPos at) {
        var hit=level.clip(new ClipContext(mob.getEyePosition(),at.getCenter(),ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,mob));
        return hit.getType()==HitResult.Type.MISS || hit.getBlockPos().equals(at);
    }

    static void tick(ServerLevel context,Band band,CompoundTag office) {
        var board=band.workOrder.getCompound("Responders");
        if (board.isEmpty() || !office.getBoolean("Run")) return;
        for (var raw:office.getList("Rules",10)) {
            var rule=(CompoundTag)raw;
            String mode=rule.getString("Mode");
            if (!mode.equals("入库") && !(mode.equals("需求") && office.getBoolean("Network"))) continue;
            if (rule.hasUUID("Worker") || !PlanetSupply.allowed(band,rule)) continue;
            var depot=rule.getCompound("Depot");
            var level=PlanetNetwork.world(context,depot);
            if (level==null || PlanetSupply.hold(level,band)) continue;
            var at=PlanetSupply.pos(depot);
            var dock=PlanetSupply.pos(rule.getCompound("Destination"));
            if (at.distManhattan(dock)!=1 || at.getY()!=dock.getY() || !CrewSpace.mayUse(level,dock,band.commander)) continue;
            var box=PlanetSupply.store(level,band,at);
            var item=CrewOrders.stack(level,rule,"Sample");
            if (box==null || item.isEmpty()) continue;
            int need=PlanetSupply.missing(level,band,rule,item,box);
            if (need<=0) continue;
            var quote=PlanetSupply.quote(level,band,rule,item);
            int amount=Math.min(need,Math.min(quote.getInt("Available"),HandJobs.capacity(box,item)));
            if (amount<=0) continue;
            long now=level.getGameTime();
            for (var id:board.getAllKeys()) {
                if (!board.hasUUID(id) || !(level.getEntity(board.getUUID(id)) instanceof PathfinderMob mob)
                        || !registered(level,mob,band,at) || !willing(level,mob,band,at.above())
                        || !EventHooks.canEntityGrief(level,mob)) continue;
                if (!at.closerToCenterThan(mob.position(),2.75) || !dock.closerToCenterThan(mob.position(),2.75)
                        || !visible(level,mob,at)
                        || !visible(level,mob,dock)) {
                    if (rule.getLong("RetryWalk")>now) continue;
                    var sites=new java.util.LinkedHashSet<BlockPos>();
                    for (var p:BlockPos.withinManhattan(at,2,0,2)) {
                        if (p.distManhattan(dock)<=2 && !p.equals(dock) && !p.equals(at)
                                && willing(level,mob,band,p)) sites.add(p.immutable());
                    }
                    if (sites.isEmpty()) continue;
                    var path=NpcWayfinder.approach(mob,sites);
                    if (path==null || !path.canReach() || !mob.getNavigation().moveTo(path,1)) continue;
                    rule.putLong("WalkEnd",now+160);
                    rule.putLong("RetryWalk",now+300);
                    break;
                }
                var inventory=PlanetSupply.port(level,rule);
                if (inventory==null) continue;
                for (int i=0;i<inventory.getSlots();i++) {
                    if (!FactoryLine.same(item,inventory.getStackInSlot(i))) continue;
                    var cargo=inventory.extractItem(i,amount,false);
                    int count=cargo.getCount();
                    HandJobs.insert(box,cargo);
                    if (!cargo.isEmpty()) mob.spawnAtLocation(cargo);
                    box.setChanged();
                    rule.putInt("Imported",rule.getInt("Imported")+count-cargo.getCount());
                    rule.putLong("Signed",quote.getLong("Signed"));
                    rule.putString("Note",mob.getName().getString()+" 到港交接");
                    rule.remove("WalkEnd");
                    mob.getNavigation().stop();
                    break;
                }
                break;
            }
        }
    }
}
