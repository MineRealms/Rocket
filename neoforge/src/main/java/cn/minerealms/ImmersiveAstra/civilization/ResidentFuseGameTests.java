package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentFuseGameTests {
    @GameTest(template = "drift_empty", batch = "resident_fuse", timeoutTicks = 120)
    public static void residentsRunFromLitTnt(GameTestHelper test) {
        var level = test.getLevel();
        var home = test.absolutePos(new BlockPos(3, 1, 3)).atY(level.getMaxBuildHeight() - 30);
        for (var pos : BlockPos.betweenClosed(home.offset(-18, -1, -12), home.offset(18, -1, 12)))
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        // The runner leaves the structure's own chunk and would freeze outside it.
        var forced = ChunkPos.rangeClosed(new ChunkPos(home.offset(-18, 0, -12)), new ChunkPos(home.offset(18, 0, 12)))
                .filter(chunk -> level.setChunkForced(chunk.x, chunk.z, true)).toList();
        Runnable release = () -> forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false));
        test.runAfterDelay(119, release);
        var resident = LunarVillage.VILLAGER.get().create(level);
        resident.moveTo(home.getX() + .5, home.getY(), home.getZ() + .5, 0, 0);
        resident.restrictTo(home, 24);
        level.addFreshEntity(resident);
        var mind = ResidentBehavior.of(resident);
        // Inside the search box, outside the hearing distance.
        var distant = fuse(test, home.offset(20, 20, 20));
        var near = new PrimedTnt[1];
        test.startSequence().thenIdle(10).thenExecute(() -> {
            test.assertTrue(!mind.fuse.live(), "A fuse out of earshot raised the alarm");
            distant.discard();
            near[0] = fuse(test, resident.blockPosition().south());
        }).thenIdle(45).thenExecute(() -> {
            boolean busy = !mind.free();
            // A failed assertion must not leave the TNT behind to explode in a later run.
            near[0].discard();
            test.assertTrue(mind.fuse.evading() && busy && resident.distanceToSqr(near[0]) > 6 * 6
                            && resident.getY() > near[0].getY() - 1,
                    "Stayed beside lit TNT or fell: " + resident.position() + ", fuse at " + near[0].position());
        }).thenWaitUntil(() -> test.assertTrue(!mind.fuse.evading(), "Kept running after the fuse was gone"))
                .thenExecute(resident::discard).thenExecute(release).thenSucceed();
    }

    private static PrimedTnt fuse(GameTestHelper test, BlockPos pos) {
        var tnt = new PrimedTnt(test.getLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5, null);
        tnt.setFuse(200);
        tnt.setNoGravity(true);
        tnt.setDeltaMovement(Vec3.ZERO);
        test.getLevel().addFreshEntity(tnt);
        return tnt;
    }
}
