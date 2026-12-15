package cn.minerealms.armory;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.registries.BuiltInRegistries;

final class ArmoryCheck {
    private static void require(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void run(ServerPlayer p) {
        var server = p.server;
        try {
            var level = p.serverLevel();
            require(!Armory.space(), "space bridge open without both hosts");
            var tab = BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(Armory.id("equipment")).orElseThrow();
            tab.buildContents(new CreativeModeTab.ItemDisplayParameters(server.getWorldData().enabledFeatures(),
                    false, server.registryAccess()));
            var paths = server.getRecipeManager().getRecipeIds().filter(id -> id.getNamespace().equals("mrarmory"))
                    .map(id -> id.getPath()).toList();
            require(tab.getDisplayItems().size()==26 && paths.size()==26, "unexpected standalone count " + paths);
            for (Gear g : Gear.values()) {
                boolean visible = g.kind != Gear.Kind.ORBIT;
                require(visible == tab.getDisplayItems().stream().anyMatch(stack -> stack.is(Armory.item(g))), g.id());
                require(visible == paths.stream().anyMatch(path -> path.endsWith("/"+g.id())), "recipe " + g.id());
            }
            p.setNoGravity(true);
            p.setPos(.5, 180, .5);
            for (Gear g : Gear.values()) if (g.kind == Gear.Kind.SABER) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Armory.item(g)));
                var battery = new ItemStack(BuiltInRegistries.ITEM.getOptional(
                        net.minecraft.resources.ResourceLocation.parse("gtceu:luv_vanadium_battery")).orElseThrow());
                var cell = com.gregtechceu.gtceu.api.capability.GTCapabilityHelper.getElectricItem(battery);
                require(cell != null && cell.charge(100_000, cell.getTier(), true, false) == 100_000, "GT charge");
                for (int test = 0; test < 4; test++) {
                    var mob = test == 1 ? EntityType.BLAZE.create(level) : EntityType.CREEPER.create(level);
                    mob.setPos(.5, 180, 2);
                    p.getAbilities().instabuild = test == 1 || test == 2;
                    p.setItemInHand(InteractionHand.OFF_HAND, test == 3 ? battery : ItemStack.EMPTY);
                    long before = cell.getCharge();
                    p.getCooldowns().removeCooldown(Armory.item(g));
                    for (int i=0;i<10;i++) p.doTick();
                    float hp = mob.getHealth();
                    p.attack(mob);
                    float loss = hp - mob.getHealth();
                    require(before-cell.getCharge()==(test==3?g.eu:0), "incorrect EU debit " + g.id());
                    require(loss == (test >= 2 ? g.damage : 0), g.id() + " case " + test + " lost " + loss);
                }
            }
            System.out.println("ARMORY_STANDALONE PASS 26 items and recipes, unpowered, immunity, 10/10/20/20, GT charge");
        } catch (Throwable t) {
            System.err.println("ARMORY_STANDALONE FAIL " + t);
            t.printStackTrace();
        } finally {server.halt(false);}
    }
}
