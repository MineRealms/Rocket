package cn.minerealms.ImmersiveAstra.frontier.gear;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.ThreatPolicyChecks;
import cn.minerealms.ImmersiveAstra.frontier.vehicle.FrontierTestPlayer;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SolarTurretTests {
    @GameTest(template = "drift_empty", batch = "solar_turret")
    public static void turretDefendsItsOwnerWithStoredPower(GameTestHelper test) {
        for (var block : BlockPos.betweenClosed(new BlockPos(2, 2, 1), new BlockPos(11, 2, 6)))
            test.setBlock(block, Blocks.STONE);
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(4, 3, 3));
        level.setBlockAndUpdate(pos, FrontierGear.TURRET.get().defaultBlockState());
        var turret = (SolarTurret) level.getBlockEntity(pos);
        var data = new CompoundTag();
        data.putInt("Charge", 10);
        data.putInt("Powder", 1);
        turret.loadAdditional(data, level.registryAccess());
        var owner = new FrontierTestPlayer(level, new GameProfile(UUID.randomUUID(), "TurretOwner"));
        turret.setOwner(owner);
        ThreatPolicyChecks.solarTurret(test, owner, () -> turret.saveWithoutMetadata(level.registryAccess()).getInt("Powder"));
    }
}
