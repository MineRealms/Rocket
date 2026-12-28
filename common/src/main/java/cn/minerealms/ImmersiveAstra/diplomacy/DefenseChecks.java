package cn.minerealms.ImmersiveAstra.diplomacy;

import cn.minerealms.ImmersiveAstra.civilization.ThreatPolicy;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** Exercise the real sponsor ledger with a damaged drill, including an already acquired target. */
public final class DefenseChecks {
    private DefenseChecks() {}

    public static void diplomacy(GameTestHelper test, ServerPlayer user) {
        var drill = (Mob) BuiltInRegistries.ENTITY_TYPE.getOptional(
                ResourceLocation.parse("immersiveastra:mercury_drill_walker")).orElseThrow().create(test.getLevel());
        drill.setHealth(drill.getMaxHealth() / 2);
        drill.setPos(user.position());
        test.assertTrue(!ThreatPolicy.threatensParty(user, drill), "Damage alone triggered a shot");
        drill.setTarget(user);
        test.assertTrue(ThreatPolicy.threatensParty(user, drill), "An attacking drill was ignored");
        var data = Envoys.book(user.server).edit(user.getUUID());
        data.putBoolean("Pact.solar", true);
        test.assertTrue(!ThreatPolicy.threatensParty(user, drill), "Trade agreement did not cancel the lock");
        Envoys.assault(user, drill);
        test.assertTrue(ThreatPolicy.threatensParty(user, drill), "A wartime attack was ignored");
        drill.setTarget(null);
        test.assertTrue(!ThreatPolicy.threatensParty(user, drill), "War authorized a first strike");
        drill.setTarget(user);
        data.remove("War.solar");
        data.putLong("Peace.solar", user.server.overworld().getGameTime() + 20);
        test.assertTrue(!ThreatPolicy.threatensParty(user, drill), "Ceasefire did not cancel the lock");
        data.remove("Peace.solar");
    }
}
