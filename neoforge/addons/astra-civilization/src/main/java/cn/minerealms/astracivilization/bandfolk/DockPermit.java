package cn.minerealms.astracivilization.bandfolk;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import static cn.minerealms.astracivilization.bandfolk.BandData.Band;

/** Bilateral, non-transferable permission on one bound barrel. Never exposes
 * general warehouses, fleet stock, automatic feed ports or a band's treasury. */
final class DockPermit {
    private static final List<String> KEYS=List.of("工具箱","备件箱");
    private static final String HOST="DockHost", GUEST="DockGuest", BY="DockSigner", SEAL="DockSeal";
    private DockPermit() {}

    static String command(ServerPlayer p,Band band,String[] words) {
        if (words.length<3 || !KEYS.contains(words[1]) || !band.canManage(p.getUUID()))
            return "/ia crew 共仓 工具箱或备件箱 邀请或接受 对方队长名，撤回时不用人名";
        var level=p.serverLevel();
        var key=words[1];
        var action=words[2];
        if (action.equals("撤回")) {
            revoke(level,band,key);
            return "已撤回 "+key+" 共仓授权，携货保留，归还前请恢复双方授权";
        }
        if (words.length!=4 || !(p.pick(6,1,false) instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK || !level.mayInteract(p,hit.getBlockPos()))
            return "请指向原队已登记的独立木桶，并写明对方在线队长名";
        var player=p.server.getPlayerList().getPlayerByName(words[3]);
        var other=player==null ? null : BandData.get(level).owned(player.getUUID());
        if (other==null || other==band) return "请指定另一队的在线队长";
        return sign(level,hit.getBlockPos(),band,p.getUUID(),other,key,action)
                ? "已"+action+" "+key+"，双方授权有效才能共用，按保留量较多的一方执行"
                : "请检查原登记、双方授权、锁、基地权限和本队在途任务";
    }

    static void revoke(ServerLevel level,Band team,String key) {
        var site=team.workOrder.getCompound(key);
        site.remove(BY);
        site.remove(SEAL);
        site.remove(GUEST);
        // A revoked guest keeps the host id so it can never become the owner by default.
        BandData.get(level).setDirty();
    }

    static boolean sign(ServerLevel level,BlockPos at,Band signer,UUID issuer,Band other,String key,String action) {
        if (!KEYS.contains(key) || signer==other || !signer.canManage(issuer)
                || !level.hasChunkAt(at) || !level.getBlockState(at).is(Blocks.BARREL)
                || HandStorage.locked(level,at) || HandStorage.streetBin(level,at)
                || !CrewSpace.mayUse(level,at,signer.commander) || !CrewSpace.mayUse(level,at,other.commander)) return false;
        var here=GlobalPos.of(level.dimension(),at);
        for (var member:List.of(signer,other)) {
            if (member.marks.containsKey(here) || here.equals(member.strongbox) || PlanetSupply.claimed(member,level,at)) return false;
            for (var k:CrewOrders.SITES) if (!k.equals(key) && CrewOrders.samePlace(member.workOrder.getCompound(k),level,at)) return false;
        }
        var site=signer.workOrder.getCompound(key);
        if (action.equals("邀请")) {
            if (site.hasUUID(HOST) || !CrewOrders.samePlace(site,level,at)
                    || HandStorage.forOrder(level,signer,at)==null) return false;
            site.putUUID(GUEST,other.commander);
            site.putUUID(BY,issuer);
            site.putUUID(SEAL,UUID.randomUUID());
        } else if (action.equals("接受")) {
            var source=other.workOrder.getCompound(key);
            if (!CrewOrders.samePlace(source,level,at) || source.hasUUID(HOST)
                    || !source.hasUUID(GUEST) || !source.getUUID(GUEST).equals(signer.commander)
                    || !source.hasUUID(SEAL) || !source.hasUUID(BY) || !other.canManage(source.getUUID(BY))
                    || !site.isEmpty() && (!site.hasUUID(HOST) || !CrewOrders.samePlace(site,level,at))
                    || site.isEmpty() && signer.workOrder.getCompound("Job").getBoolean("Active")
                    || HandStorage.forOrder(level,other,at)==null) return false;
            var guest=source.copy();
            guest.remove(GUEST);
            guest.putUUID(HOST,other.commander);
            guest.putUUID(BY,issuer);
            signer.workOrder.put(key,guest);
        } else return false;
        BandData.get(level).setDirty();
        return true;
    }

    static boolean valid(ServerLevel level,BlockPos at,Band guest) {
        for (var key:KEYS) {
            var site=guest.workOrder.getCompound(key);
            if (!site.hasUUID(HOST) || !CrewOrders.samePlace(site,level,at)) continue;
            var host=BandData.get(level).owned(site.getUUID(HOST));
            if (host==null || !site.hasUUID(BY) || !guest.canManage(site.getUUID(BY))
                    || !site.hasUUID(SEAL) || !level.hasChunkAt(at) || !level.getBlockState(at).is(Blocks.BARREL)
                    || !CrewSpace.mayUse(level,at,host.commander) || !CrewSpace.mayUse(level,at,guest.commander)
                    || HandStorage.locked(level,at) || HandStorage.streetBin(level,at)) return false;
            var source=host.workOrder.getCompound(key);
            return CrewOrders.samePlace(source,level,at) && !source.hasUUID(HOST)
                    && source.hasUUID(GUEST) && source.getUUID(GUEST).equals(guest.commander)
                    && source.hasUUID(BY) && host.canManage(source.getUUID(BY))
                    && source.hasUUID(SEAL) && source.getUUID(SEAL).equals(site.getUUID(SEAL));
        }
        return true;
    }

    static boolean paired(ServerLevel level,BlockPos at,String key,Band team,Band other) {
        if (!KEYS.contains(key)) return false;
        var site=team.workOrder.getCompound(key);
        if (!CrewOrders.samePlace(site,level,at)) return false;
        var peer=other.workOrder.getCompound(key);
        return site.hasUUID(HOST) && site.getUUID(HOST).equals(other.commander) && valid(level,at,team)
                || peer.hasUUID(HOST) && peer.getUUID(HOST).equals(team.commander) && !site.hasUUID(HOST);
    }

    static int reserve(CrewOrder w,String key,ItemStack item) {
        if (!KEYS.contains(key)) return 0;
        var site=w.band.workOrder.getCompound(key);
        boolean guest=site.hasUUID(HOST);
        if (!guest && !site.hasUUID(GUEST)) return 0;
        var at=w.site(key);
        if (at==null || !valid(w.level,at,w.band)) return Integer.MAX_VALUE/2;
        var other=BandData.get(w.level).owned(site.getUUID(guest?HOST:GUEST));
        if (other==null || !CrewOrders.samePlace(other.workOrder.getCompound(key),w.level,at)
                || !valid(w.level,at,other)) return 0;
        return CrewOrder.reserve(other.workOrder,key,item);
    }
}
