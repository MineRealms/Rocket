package cn.minerealms.ImmersiveAstra.compat.tacz;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("iacabin")
@PrefixGameTestTemplate(false)
public final class TaczGameTests {
    @GameTest(template = "shell")
    public static void chambering(GameTestHelper t) {
        if (!ModList.get().isLoaded("tacz")) {
            t.assertTrue(!TaczIntegration.enabled() && !TaczIntegration.retrofitEnabled(), "missing optional mod");
            t.succeed();
            return;
        }
        if (!TaczIntegration.enabled()) {
            t.assertTrue(!TaczPlatform.enabled() && !TaczIntegration.retrofitEnabled(), "API failed to initialize");
            t.assertTrue(t.getLevel().getRecipeManager().getRecipeIds().noneMatch(id -> id.toString().contains("depleted_uranium_round")),
                    "ammo recipe exposed with TaCZ disabled");
            t.succeed();
            return;
        }
        var p = new FakePlayer(t.getLevel(), new GameProfile(UUID.randomUUID(), "IAChamber"));
        p.setShiftKeyDown(true);
        var gun = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:modern_kinetic_gun")));
        var rounds = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:ammo")), 10);
        rounds.getOrCreateTag().putString("AmmoId", TaczIntegration.ROUND);
        gun.getOrCreateTag().putString("GunId", "immersiveastra:arclight_amr");
        gun.getOrCreateTag().putString("CustomProbe", "original");
        t.assertTrue(TaczIntegration.isGun(gun), "Arclight index unavailable");
        p.setItemInHand(InteractionHand.OFF_HAND, rounds);
        for (String model : new String[]{"m95", "m107"}) {
            rounds.getOrCreateTag().putString("AmmoId", TaczIntegration.ROUND);
            gun.getOrCreateTag().putString("GunId", "tacz:" + model);
            gun.getOrCreateTag().putInt("GunCurrentAmmoCount", 1);
            p.setItemInHand(InteractionHand.MAIN_HAND, gun.copy());
            t.assertTrue(TaczIntegration.changeAmmo(p) && ItemStack.matches(p.getMainHandItem(), gun), "loaded switch");
            gun.getOrCreateTag().putInt("GunCurrentAmmoCount", 0);
            gun.getOrCreateTag().putBoolean("HasBulletInBarrel", true);
            p.setItemInHand(InteractionHand.MAIN_HAND, gun.copy());
            t.assertTrue(TaczIntegration.changeAmmo(p) && ItemStack.matches(p.getMainHandItem(), gun), "chamber not empty");
            gun.getOrCreateTag().putBoolean("HasBulletInBarrel", false);
            p.setItemInHand(InteractionHand.MAIN_HAND, gun.copy());
            t.assertTrue(TaczIntegration.changeAmmo(p), "missing conversion " + model);
            t.assertTrue(p.getMainHandItem().getOrCreateTag().getString("GunId").equals("immersiveastra:" + model + "_du"),
                    "conversion refused " + model);
            rounds.getOrCreateTag().putString("AmmoId", "tacz:50bmg");
            t.assertTrue(TaczIntegration.changeAmmo(p) && ItemStack.matches(p.getMainHandItem(), gun)
                    && rounds.getCount() == 10, "conversion not reversible " + model);
        }
        t.assertTrue(t.getLevel().getRecipeManager().getRecipeIds().anyMatch(id -> id.toString().contains("depleted_uranium_round")),
                "missing GT ammunition recipe");
        TaczRetrofitChecks.runAmmoBatch(t);
        t.succeed();
    }

    @GameTest(template = "shell")
    public static void recoil(GameTestHelper t) {
        t.assertTrue(RecoilProfile.impulse(0, true, .25, 0, false) == .25, "weightless crawl lost recoil");
        t.assertTrue(RecoilProfile.impulse(0, false, .25, 0, true) == .2, "space retrofit bonus");
        t.assertTrue(RecoilProfile.impulse(.5, true, .25, .05, false) == .15, "partial support");
        t.assertTrue(RecoilProfile.limit(1, .25) == 0 && RecoilProfile.limit(-1, .25) == .25, "drift cap");
        t.assertTrue(RecoilProfile.forAmmo("tacz:9mm") < RecoilProfile.forAmmo("tacz:556x45"), "caliber");
        t.succeed();
    }

    @GameTest(template = "shell")
    public static void barrelHeat(GameTestHelper t) {
        for (int rpm : new int[]{50, 150, 300, 600, 1200}) {
            var heat = new VacuumHeat(0, 0, false);
            for (int shot = 0; shot < 500 && !heat.locked(); shot++) heat = heat.fired(Math.round(shot * 1200d / rpm));
            t.assertTrue(heat.locked() == rpm > 150, "Wrong sustained fire at " + rpm + " RPM");
            if (!heat.locked()) continue;
            t.assertTrue(heat.seconds() == 6 && heat.at(heat.tick() + 119).locked() && !heat.at(heat.tick() + 120).locked()
                    && heat.at(heat.tick() + 200).value() == 0, "Wrong cooling after " + rpm + " RPM");
        }
        t.succeed();
    }

    @GameTest(template = "shell")
    public static void vacuumFire(GameTestHelper t) throws ReflectiveOperationException {
        if (TaczIntegration.enabled()) {
            VacuumFireChecks.verify(t);
            System.out.println("IA_TACZ_VACUUM_PASS");
        }
        t.succeed();
    }

    @GameTest(template = "shell")
    public static void vacuumSeal(GameTestHelper t) {
        if (TaczIntegration.enabled() && TaczPlatform.vacuumSeal()) {
            TaczRetrofitChecks.verifySeal(t);
            System.out.println("IA_TACZ_SEAL_PASS");
        }
        t.succeed();
    }

    @GameTest(template = "shell")
    public static void retrofit(GameTestHelper t) {
        if (TaczIntegration.retrofitEnabled()) {
            TaczRetrofitChecks.verify(t);
            System.out.println("IA_TACZ_ASSEMBLER_PASS");
        }
        t.succeed();
    }
}
