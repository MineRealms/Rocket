package cn.minerealms.ImmersiveAstra.belt.salvage;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageBook.*;

/** Permanently rivet a static panel to a free face. Never copy a container or block entity. */
final class RockFrame {
    private RockFrame() {}

    static boolean attach(ServerPlayer player, Row row) {
        var level=player.serverLevel();
        var book=of(level);
        var held=player.getMainHandItem();
        if(!book.writable() || !row.active() || row.view==null || !row.readyNatural()
                || !Salvage.sameOwner(player,row) || row.towing || row.target!=null || row.spinning
                || !row.aligned() || row.parent!=null || row.subfragment!=null
                || held.isEmpty() || !(held.getItem() instanceof BlockItem item)) return false;
        var state=item.getBlock().defaultBlockState();
        var hull=row.hull;
        if(!Salvage.frameMaterial(state) || state.hasBlockEntity()
                || hull.cells.stream().filter(c->Salvage.frameMaterial(c.state())).count()>=32) return false;
        Vec3 offset=row.pos.add(-.5,0,-.5);
        var eye=player.getEyePosition().subtract(offset);
        var end=eye.add(player.getLookAngle().scale(6));
        var boxes=hull.cells.stream().map(c->new AABB(c.pos())).toList();
        var hit=AABB.clip(boxes,eye,end,BlockPos.ZERO);
        if(hit==null)return false;
        var local=BlockPos.containing(hit.getLocation().relative(hit.getDirection(),1e-5));
        int r=row.naturalRadius;
        if(Math.abs(local.getX())>r || Math.abs(local.getZ())>r || local.getY()<0 || local.getY()>2*r
                || hull.cells.stream().anyMatch(c->c.pos().equals(local)))return false;
        var target=new AABB(local).move(offset).deflate(1e-6);
        if(!SalvageMotion.loaded(level,target))return false;
        var cells=new ArrayList<>(hull.cells);
        cells.add(new Hull.Cell(local,state));
        var next=Hull.natural(cells);
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(target.minX,target.minY,target.minZ),
                BlockPos.containing(target.maxX,target.maxY,target.maxZ))) {
            if(!level.isEmptyBlock(pos) || !Salvage.canWork(player,pos) || Salvage.claimed(level,pos)
                    || !SalvagePlatform.placeAllowed(player,SalvagePlatform.snapshot(level,pos.immutable(),2)))return false;
        }
        if(row.hull!=hull || !row.active() || row.view==null || row.spinning || row.towing
                || held!=player.getMainHandItem() || held.isEmpty() || !Salvage.sameOwner(player,row)
                || !SalvageMotion.fits(level,next,row.pos,row.view))return false;
        row.hull=next;
        if(!book.commit(row)){row.hull=hull;return false;}
        if(!player.isCreative())held.shrink(1);
        row.view.attach(row);
        return true;
    }
}
