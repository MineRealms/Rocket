package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.common.data.GTMachines;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Imitation180Tests {
    @GameTest(template="hand_meadow",batch="teaching180_guard")
    public static void conditionalRepeat(GameTestHelper t) {
        RehearsalChecks180.longLine(t);
    }

    @GameTest(template="hand_meadow",batch="teaching180_resume",timeoutTicks=2400)
    public static void resumeAndDeliver(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) {t.succeed();return;}
        IndustrialChecks180.start(t);
    }
}

// Loaded only by the optional GT scenario.
final class TeachingPlatform180 {
    static ServerPlayer teacher(ServerLevel l,UUID id) {
        return new FakePlayer(l,new com.mojang.authlib.GameProfile(id,"Tutor"));
    }

    static BlockState press(int tier) { return GTMachines.COMPRESSOR[tier].defaultBlockState(); }
    static BlockState alloy() { return GTMachines.ALLOY_SMELTER[1].defaultBlockState(); }

    static void open(ServerPlayer p,AbstractContainerMenu menu) {
        p.containerMenu=menu;
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Open(p,menu));
    }

    static void close(ServerPlayer p) {
        MinecraftForge.EVENT_BUS.post(new PlayerContainerEvent.Close(p,p.containerMenu));
        p.containerMenu=p.inventoryMenu;
    }
}
