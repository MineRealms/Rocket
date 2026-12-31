package cn.minerealms.ImmersiveAstra.compat.tacz;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.ForgeRegistries;

final class VacuumFireChecks {
    private VacuumFireChecks() {}

    static void verify(GameTestHelper test) throws ReflectiveOperationException {
        var ground = shooter(test.getLevel());
        test.assertTrue(!VacuumFire.inVacuum(ground) && !fire(ground), "A stock gun was blocked in air");
        test.assertTrue(friction(bullet(ground)) > .005f, "A bullet lost its drag in air");

        ServerLevel moon = null, orbit = null;
        for (var level : test.getLevel().getServer().getAllLevels()) {
            if (!PlanetRegistry.vacuum(level)) continue;
            if (PlanetRegistry.weightless(level)) orbit = level;
            else moon = level;
        }
        test.assertTrue(moon != null && orbit != null, "The pack has no vacuum surface or orbit");
        for (var level : new ServerLevel[]{moon, orbit}) {
            var name = level.dimension().location();
            var player = shooter(level);
            test.assertTrue(VacuumFire.inVacuum(player), "Open space at " + name + " is not a vacuum");
            test.assertTrue(fire(player) == TaczPlatform.vacuumSeal(), "An unsealed gun fired at " + name);
            VacuumFire.seal(player.getMainHandItem());
            test.assertTrue(!fire(player), "A sealed gun was blocked at " + name);
            var first = bullet(player);
            var second = bullet(player);
            test.assertTrue(friction(first) < .001f && friction(second) < .001f, "Air drag remains at " + name);
            test.assertTrue((field(first, "gravity") == 0) == (level == orbit), "Wrong bullet drop at " + name);
            test.assertTrue(VacuumFire.heat(player.getMainHandItem()).value() == 40, "Two pellets of one shot heated the barrel twice");
            int shots = 1;
            while (!fire(player) && shots < 100) {
                bullet(player);
                shots++;
            }
            test.assertTrue(shots == 25 && VacuumFire.heat(player.getMainHandItem()).locked(),
                    "The barrel should lock after 25 shots in one tick, not " + shots);
        }
        var amr = gun("immersiveastra:arclight_amr");
        test.assertTrue(VacuumFire.sealed(amr), "The Arclight needs a refit for the vacuum it was built for");
    }

    private static ItemStack gun(String id) {
        var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("tacz:modern_kinetic_gun")));
        stack.getOrCreateTag().putString("GunId", id);
        return stack;
    }

    private static FakePlayer shooter(ServerLevel level) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "IAVacuum"));
        player.setPos(8.5, level.getMaxBuildHeight() - 20, 8.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, gun("tacz:m4a1"));
        return player;
    }

    /** Posts the event TaCZ sends for a discharge. True when IA stops it. */
    private static boolean fire(LivingEntity shooter) throws ReflectiveOperationException {
        var event = (Event) Class.forName("com.tacz.guns.api.event.common.GunFireEvent")
                .getConstructor(LivingEntity.class, ItemStack.class, LogicalSide.class)
                .newInstance(shooter, shooter.getMainHandItem(), LogicalSide.SERVER);
        return MinecraftForge.EVENT_BUS.post(event);
    }

    private static Projectile bullet(LivingEntity shooter) throws ReflectiveOperationException {
        var bullet = (Projectile) ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse("tacz:bullet")).create(shooter.level());
        bullet.setOwner(shooter);
        set(bullet, "friction", .01f);
        set(bullet, "gravity", .05f);
        VacuumFire.spawned(bullet);
        return bullet;
    }

    private static float friction(Projectile bullet) throws ReflectiveOperationException { return field(bullet, "friction"); }

    private static float field(Projectile bullet, String name) throws ReflectiveOperationException {
        var field = bullet.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getFloat(bullet);
    }

    private static void set(Projectile bullet, String name, float value) throws ReflectiveOperationException {
        var field = bullet.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setFloat(bullet, value);
    }
}
