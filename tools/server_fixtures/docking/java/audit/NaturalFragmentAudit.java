package cn.minerealms.ImmersiveAstra.belt.salvage;

import cn.minerealms.ImmersiveAstra.belt.asteroid.Asteroids;
import cn.minerealms.ImmersiveAstra.belt.asteroid.DebrisWork;
import cn.minerealms.ImmersiveAstra.belt.asteroid.NaturalFragmentReplayAudit;
import cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout;
import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.BeltRegions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;

import static cn.minerealms.ImmersiveAstra.belt.salvage.SalvageBook.*;

final class NaturalFragmentAudit {
    private NaturalFragmentAudit() {}

    static void start(ServerLevel level, ServerPlayer owner, ServerPlayer guest) {
        var row = cutFragment(level, owner);
        require(row.hull.natural && row.view != null && row.towing && row.naturalReady, "one authorized tow");
        var start = row.pos;
        require(row.hull.cells.size() == 5 || row.hull.cells.size() == 31, "bounded fragment");
        var legacy = row.snapshot();
        legacy.remove("NaturalRadius");
        var restoredLegacy = new Row(legacy);
        require(restoredLegacy.detachment().offsets().equals(row.detachment().offsets()),
                "legacy fragment keeps the source mask");
        sourceIsEmpty(level, row);
        require(!Salvage.packTow(owner), "cannot stow natural material for transfer");
        owner.setPos(start.add(8, 3, 0));
        for (int i = 0; i < 12; i++)
            require(SalvageMotion.move(level, row, new Vec3(0, .5, 0)), "clear swept motion");
        guest.setPos(row.pos.add(5, 0, 0));
        require(!Salvage.land(guest, row, false), "non-owner cannot park");
        owner.setPos(row.pos.add(-5, 0, 0));
        var obstacle = row.anchor().offset(row.hull.cells.get(0).pos());
        require(level.setBlockAndUpdate(obstacle, Blocks.OBSIDIAN.defaultBlockState()), "place test obstruction");
        require(!Salvage.land(owner, row, false) && level.getBlockState(obstacle).is(Blocks.OBSIDIAN),
                "occupied berth rejected without replacing blocks");
        level.removeBlock(obstacle, false);
        require(Salvage.land(owner, row, false), "park on the grid");
        require(row.active() && !row.towing && row.pos.equals(start.add(0, 6, 0)), "new parked pose persisted");
        noPlacedBlocks(level, row);
        spinAndSplit(level, owner, guest, row);
        ruin(level, owner, guest);
        System.out.println("NATURAL_FRAGMENT CHECKPOINT " + row.id);
    }

    static void resume(ServerLevel level, ServerPlayer owner) {
        var rows = of(level).rows.values().stream().filter(r -> r.hull.natural && owner.getUUID().equals(r.owner)).toList();
        require(rows.size() == 2, "two parts after restart");
        var row = rows.stream().filter(r -> r.parent == null).findFirst().orElseThrow();
        var part = row.subfragment;
        require(part != null && rows.contains(part) && part.journal() == row
                && !java.nio.file.Files.exists(of(level).path(part.id)), "both parts share one disk manifest");
        warm(level, row.anchor(), 1);
        warm(level, part.anchor(), 1);
        require(row.active() && !row.towing && row.pos.equals(Vec3.atBottomCenterOf(row.source.above(6))),
                "same parked pose after restart");
        sourceIsEmpty(level, row);
        require(row.naturalReady && (row.view != null || Salvage.spawn(level, row)), "source replay permits one view");
        require(!Salvage.spawn(level, row) && row.view != null, "duplicate view refused");
        require(Hull.decode(row.hull.encode()).cells.equals(row.hull.cells), "original block states round-trip");
        require(part.active() && !part.towing && part.pos.equals(row.pos.add(-6, 0, 0))
                && (part.view != null || Salvage.spawn(level, part)), "second piece parked at its own pose");
        require(row.hull.cells.size() + part.hull.cells.size() == row.detachment().offsets().size(),
                "split volume conserved across restart");
        require(partsMatchTumbledSource(row,part), "rotated shape survives source replay and restart");
        NaturalFragmentReplayAudit.run(level, row.detachment());
        noPlacedBlocks(level, row);
        noPlacedBlocks(level, part);
        var wreck = of(level).rows.values().stream().filter(r -> r.ruinOrigin != null && owner.getUUID().equals(r.owner))
                .findFirst().orElseThrow();
        require(wreck.active() && !wreck.towing && wreck.hull.cells.size() == 52
                && !wreck.anchor().equals(wreck.ruinOrigin), "only the authorized ruin module moved");
        System.out.println("NATURAL_FRAGMENT RESTORED " + row.id);
    }

    private static void spinAndSplit(ServerLevel level, ServerPlayer owner, ServerPlayer guest, Row row) {
        var original = row.hull;
        var blocker = row.anchor().offset(0,row.naturalRadius,row.naturalRadius+1);
        require(level.setBlockAndUpdate(blocker, Blocks.OBSIDIAN.defaultBlockState()), "place rotation obstruction");
        require(!Salvage.turnNatural(owner,row) && row.hull==original, "sweep rejects a block outside the original geometry");
        level.removeBlock(blocker,false);
        require(!Salvage.setSpin(guest,row,true) && Salvage.setSpin(owner,row,true), "only owner can start spin");
        row.view.tickCount = 60;
        SalvageMotion.tick(level,row);
        require(row.spinning && !row.hull.cells.equals(original.cells) && !row.hull.boxes.equals(original.boxes),
                "one timed quarter-turn updates the authoritative geometry");
        require(row.view.hull == row.hull && row.view.publicCells().keySet().equals(
                row.hull.cells.stream().map(Hull.Cell::pos).collect(java.util.stream.Collectors.toSet())),
                "collision and projected cells use one geometry");
        assertTurnedCollision(level,guest,row,original);
        require(Salvage.setSpin(owner,row,false) && !Salvage.splitNatural(guest,row)
                && Salvage.splitNatural(owner,row), "only owner can split the parked fragment");
        var part=row.subfragment;
        require(part != null && part.view != null && !Salvage.splitNatural(owner,row) && !Salvage.splitNatural(owner,part),
                "one atomic split and no repeat split of either piece");
        require(partsMatchTumbledSource(row,part), "parts contain each tumbled voxel exactly once");
        owner.setPos(row.pos.add(0,0,-8));
        for (int i=0;i<12;i++) require(SalvageMotion.move(level,part,new Vec3(-.5,0,0)), "tow separated piece");
        require(Salvage.land(owner,part,false), "park the second piece");
        noPlacedBlocks(level,part);
    }

    private static void assertTurnedCollision(ServerLevel level, ServerPlayer guest, Row row, Hull old) {
        row.view.tickCount = 61;
        row.view.tick();
        var down = new Vec3(0,-.5,0);
        for (var cell : row.hull.cells) {
            var p = cell.pos();
            if (row.hull.cells.stream().anyMatch(other -> other.pos().equals(p.above()))) continue;
            var point = row.pos.add(p.getX(),p.getY()+1.25,p.getZ());
            var probe = new AABB(point.x-.1,point.y,point.z-.1,point.x+.1,point.y+.25,point.z+.1);
            if (old.intersects(row.pos,probe.expandTowards(down))) continue;
            var actual = Entity.collideBoundingBox(guest,down,probe,level,List.of());
            require(Math.abs(actual.y+.25)<1e-4,"rotated box clips at the new surface");
            return;
        }
        throw new AssertionError("Expected a newly exposed rotated surface");
    }

    private static boolean partsMatchTumbledSource(Row row, Row part) {
        var both = new java.util.HashSet<>(row.hull.cells);
        both.addAll(part.hull.cells);
        var source = row.detachment();
        var original = Hull.natural(source.offsets().stream().map(pos -> new Hull.Cell(pos,source.state())).toList());
        return both.equals(new java.util.HashSet<>(original.tumble(row.naturalRadius).cells));
    }

    private static void ruin(ServerLevel level, ServerPlayer owner, ServerPlayer guest) {
        var rock=BeltField.rock(level.getSeed(),0,0);
        var left=new BlockPos(rock.x()+RuinLayout.palletX(rock,-1),rock.y()+RuinLayout.PALLET_Y,
                rock.z()+RuinLayout.palletZ(rock));
        var right=new BlockPos(rock.x()+RuinLayout.palletX(rock,1),left.getY(),left.getZ());
        warm(level,left,2);
        warm(level,right,2);
        require(left.equals(Salvage.ruinPalletAt(level,left)) && right.equals(Salvage.ruinPalletAt(level,right)),
                "only generated sockets are ruin targets");
        aimAtBarrel(guest,right);
        var marker=SalvagePlatform.snapshot(level,right.above(),2);
        require(SalvagePlatform.placeAllowed(guest,marker),"record a player's authorized barrel placement");
        guest.setPos(guest.position().add(0,10,0));
        aimAtBarrel(owner,right);
        require(!Salvage.act(owner,"ruin") && level.getBlockState(right.above()).is(Blocks.BARREL),
                "player-modified ruin module cannot be taken");
        aimAtBarrel(owner,left);
        require(Salvage.act(owner,"ruin"),"cut a complete and unmodified ruin cargo module");
        var row=of(level).tow(owner.getUUID());
        require(row != null && left.equals(row.ruinOrigin) && row.hull.cells.size()==52 && row.view != null,
                "ruin module keeps one manifest");
        owner.setPos(row.pos.add(0,0,7));
        for(int i=0;i<4;i++) require(SalvageMotion.move(level,row,new Vec3(0,.5,0)), "tow module clear of its pedestal");
        require(Salvage.act(owner,"hold") && level.getBlockState(left.above()).isAir()
                && level.getBlockState(right.above()).is(Blocks.BARREL), "hold one ruin module and leave the occupied one");
    }

    private static void aimAtBarrel(ServerPlayer player, BlockPos anchor) {
        player.setPos(Vec3.atBottomCenterOf(anchor).add(0,0,4.5));
        player.setYRot(180);
        player.setXRot((float)Math.toDegrees(Math.atan2(player.getEyeY()-anchor.getY()-1.5,4.5)));
        player.setOldPosAndRot();
    }

    private static Row cutFragment(ServerLevel level, ServerPlayer owner) {
        int sampled = 0;
        for (var rock : BeltRegions.nearby(level, 12000, 12000, 3000)) {
            if (rock.r() >= BeltField.LARGE || rock.site() != BeltField.NONE || rock.type() > BeltField.STONE
                    || !BeltRegions.virtual(level, rock)) continue;
            if (++sampled > 6) break;
            warm(level, new BlockPos(rock.x(), rock.y(), rock.z()), 4);
            for (int dx : new int[]{-40, 0, 40}) for (int dz : new int[]{-40, 0, 40})
                for (var fragment : DebrisWork.nearby(level, new Vec3(rock.x()+dx, rock.y(), rock.z()+dz), 32)) {
                    if (fragment.radius() > 2 || fragment.body().rock().r() >= BeltField.LARGE) continue;
                    var point = fragment.point();
                    if (Asteroids.intersects(level, fragment.bounds().move(0, 5, 0).expandTowards(0, 4, 0)))
                        continue;
                    owner.setPos(point.add(0, 4, 0));
                    owner.setXRot(90);
                    owner.setOldPosAndRot();
                    if (Salvage.act(owner, "fracture")) return of(level).tow(owner.getUUID());
                }
        }
        throw new AssertionError("Expected an isolated natural fragment with clear overhead space");
    }

    private static void warm(ServerLevel level, BlockPos pos, int radius) {
        for (int x=-radius; x<=radius; x++) for (int z=-radius; z<=radius; z++)
            level.getChunk((pos.getX() >> 4)+x,(pos.getZ() >> 4)+z);
    }

    private static void sourceIsEmpty(ServerLevel level, Row row) {
        for (var pos : row.detachment().offsets())
            require(Asteroids.material(level, row.source.offset(pos)) == 0, "source remains cut");
    }

    private static void noPlacedBlocks(ServerLevel level, Row row) {
        for (var cell : row.hull.cells)
            require(level.getBlockState(row.anchor().offset(cell.pos())).isAir(), "no second copy as a block");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("Natural fragment: " + message);
    }
}
