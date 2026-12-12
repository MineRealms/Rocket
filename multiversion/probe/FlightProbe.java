package test;

import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

// Isolated GCYR development server only. Never part of the released mod.
@EventBusSubscriber(modid="gcyr")
public class FlightProbe {
    private static int i = -1;
    private static int changes;
    private static int waiting;
    private static java.util.UUID id;
    private static boolean done;
    @SubscribeEvent
    public static void run(ServerTickEvent.Post event) {
        if (done) return;
        try {
            var server = event.getServer();
            var level = server.overworld();
            var space = server.getLevel(SpaceRuntime.SPACE);
            var pilot = FakePlayerFactory.getMinecraft(level);
            var pad = new BlockPos(8, 286, 8);
            level.setBlockAndUpdate(pad, Blocks.IRON_BLOCK.defaultBlockState());
            pilot.setPos(8, 287, 11);
            var hand = InteractionHand.MAIN_HAND;
            var hit = new BlockHitResult(Vec3.atCenterOf(pad), Direction.UP, pad, false);
            if (i < HvPropulsion.values().length) {
                var vehicle = i < 0 ? HvVehicle.P01 : HvVehicle.L10;
                var profile = HvPropulsion.values()[Math.max(i,0)];
                var kit = Propulsion.flightKit(vehicle, profile);
                if (id == null) {
                    pilot.setItemInHand(hand, new ItemStack(kit));
                    if (!kit.useOn(new UseOnContext(pilot, hand, hit)).consumesAction())
                        throw new AssertionError("Rejected " + vehicle + profile);
                    id = level.getEntitiesOfClass(FlightRocket.class, new AABB(pad).inflate(6)).getFirst().getUUID();
                    changes = 0;
                }
                var target = changes == 1 ? space : level;
                if (!(target.getEntity(id) instanceof FlightRocket rocket)) {
                    if (++waiting > 160) throw new AssertionError("Missing " + id + " after transfer " + changes);
                    return;
                }
                waiting = 0;
                for (int t = 0; t < 120 && !rocket.landed(); t++) {
                    rocket.tick();
                    if (rocket.isRemoved()) {
                        System.out.println("ASTRA_CROSS " + rocket.getRemovalReason() + " " + rocket.position());
                        changes++;
                        return;
                    }
                }
                if (!rocket.landed()) return;
                if (changes != 2 || !rocket.interact(pilot,hand).consumesAction() || !rocket.isRemoved()
                        || rocket.interact(pilot,hand).consumesAction())
                    throw new AssertionError("Recovery " + vehicle + profile);
                System.out.println("ASTRA_RECOVERED " + vehicle + " " + profile + " transfers=" + changes);
                if (AlfheimTravel.qualified(pilot) != (i == HvPropulsion.values().length-1))
                    throw new AssertionError("Unexpected permits " + profile);
                i++;
                id = null;
                return;
            }
            done = true;
            server.getRecipeManager().getRecipes().stream().map(recipe -> recipe.id().toString())
                    .filter(name -> name.startsWith("immersiveastra:")).sorted()
                    .forEach(name -> System.out.println("ASTRA_RECIPE " + name));
            System.out.println("ASTRA_PROBE_PASS");
        } catch (Throwable error) {
            done = true;
            error.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL");
        }
    }
}
