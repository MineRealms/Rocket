package cn.minerealms.ImmersiveAstra.orbitalmagic.thaum;

import cn.minerealms.ImmersiveAstra.orbitalmagic.OrbitalMagic;
import dev.tc4port.thaumcraft.api.event.AdvancedAlchemyFurnaceEvent;
import dev.tc4port.thaumcraft.api.event.WorldProtection;
import dev.tc4port.thaumcraft.api.research.ResearchApi;
import dev.tc4port.thaumcraft.api.research.ResearchKey;
import dev.tc4port.thaumcraft.block.entity.AdvancedAlchemyFurnaceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;

/** Loaded only after ModList has confirmed the TC4R provider. */
final class ThaumcraftIntegration {
    private static final int HOT_BASELINE = 5;
    private static final int COLD_THRESHOLD = 20;
    private static final int MAX_TICKS_SAVED = 25;

    private ThaumcraftIntegration() {}

    static void install() {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, AdvancedAlchemyFurnaceEvent.Processed.class,
                ThaumcraftIntegration::processed);
    }

    static boolean hasResearch(ServerPlayer player, String key) {
        return ResearchApi.isComplete(player, ResearchKey.parse(key));
    }

    static boolean isFurnace(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AdvancedAlchemyFurnaceBlockEntity furnace && furnace.core() == furnace;
    }

    static boolean canBind(ServerPlayer player, BlockPos target) {
        var level = player.serverLevel();
        return level.mayInteract(player, target)
                && WorldProtection.allow(level, target, WorldProtection.Action.MODIFY, player);
    }

    private static void processed(AdvancedAlchemyFurnaceEvent.Processed event) {
        int cooldown = event.cooldown();
        var level = event.level();
        var furnace = event.furnace();
        if (cooldown <= COLD_THRESHOLD || event.consumed().isEmpty() || event.aspects().amounts().isEmpty()
                || !isFurnace(level, furnace)) {
            return;
        }
        for (Direction direction : Direction.values()) {
            var pos = furnace.relative(direction);
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof Thermoregulator regulator)) continue;
            var station = regulator.operatingStation(level, furnace);
            if (station == null || !OrbitalMagic.trySpend(level, station, regulator.batchCost(level, station))) continue;
            int saved = Math.min(MAX_TICKS_SAVED, (cooldown - HOT_BASELINE) / 2);
            event.setCooldown(cooldown - saved);
            OrbitalMagic.recordFurnace(level, station, regulator.operator());
            return;
        }
    }
}
