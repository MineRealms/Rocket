package cn.minerealms.ImmersiveAstra.environment.equipment;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class HabitatEquipmentGameTests {
    @GameTest(template = "habitat_gear_empty")
    public static void defensivePulse(GameTestHelper helper) {
        int cost = FieldTools.PulseDefender.COST;
        var tool = HabitatEquipment.PULSE.get().getDefaultInstance();
        var otherTool = HabitatEquipment.PULSE.get().getDefaultInstance();
        var battery = tool.getCapability(ForgeCapabilities.ENERGY).orElseThrow(
                () -> new IllegalStateException("missing Forge Energy capability"));
        helper.assertTrue(battery.receiveEnergy(cost, true) == cost && battery.getEnergyStored() == 0,
                "Charging simulation mutated the tool");
        helper.assertTrue(battery.receiveEnergy(cost, false) == cost
                        && GearPower.stored(tool) == cost && GearPower.stored(otherTool) == 0,
                "Charge did not stay on the charged item");

        var operator = helper.makeMockSurvivalPlayer();
        var pig = helper.spawn(EntityType.PIG, new BlockPos(2, 1, 2));
        var otherPlayer = helper.makeMockSurvivalPlayer();
        helper.assertTrue(!FieldTools.PulseDefender.pulse(operator, pig, tool)
                        && !FieldTools.PulseDefender.pulse(operator, otherPlayer, tool) && GearPower.stored(tool) == cost,
                "Pulse accepted a non-hostile creature or another player");

        var zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(3, 1, 2));
        float health = zombie.getHealth();
        helper.assertTrue(FieldTools.PulseDefender.pulse(operator, zombie, tool)
                        && zombie.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && zombie.hasEffect(MobEffects.WEAKNESS)
                        && zombie.getHealth() == health && GearPower.stored(tool) == 0,
                "Pulse failed to spend charge and debuff the hostile mob");
        helper.assertTrue(!FieldTools.PulseDefender.pulse(operator, zombie, tool), "An empty pulse projector still fired");
        helper.succeed();
    }

    @GameTest(template = "habitat_gear_empty")
    public static void exoskeletonLanding(GameTestHelper helper) {
        var operator = helper.makeMockSurvivalPlayer();
        var frame = HabitatEquipment.FRAME.get().getDefaultInstance();
        operator.setItemSlot(EquipmentSlot.LEGS, frame);
        helper.assertTrue(HabitatEquipment.recharge(frame, HabitatEquipment.FALL_COST, false) == HabitatEquipment.FALL_COST,
                "Field service did not recharge the exoskeleton");
        var fall = new LivingFallEvent(operator, 12F, 1F);
        HabitatEquipment.stabilizeLanding(fall);
        helper.assertTrue(fall.getDistance() == 7F && GearPower.stored(frame) == 0,
                "The exoskeleton did not absorb five blocks of fall distance or charge the exact cost");
        var depleted = new LivingFallEvent(operator, 12F, 1F);
        HabitatEquipment.stabilizeLanding(depleted);
        helper.assertTrue(depleted.getDistance() == 12F, "An unpowered exoskeleton slowed a fall");
        helper.succeed();
    }

    @GameTest(template = "habitat_gear_empty", timeoutTicks = RescueFlare.PHASE_TICKS + 40)
    public static void rescueBeaconExpiry(GameTestHelper helper) {
        var beacon = HabitatEquipment.FLARE.get();
        var pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos.below(), net.minecraft.world.level.block.Blocks.STONE);
        var lastPhase = beacon.defaultBlockState().setValue(RescueFlare.REMAINING, 1);
        helper.setBlock(pos, lastPhase);
        var absolute = helper.absolutePos(pos);
        var level = helper.getLevel();
        helper.assertTrue(lastPhase.canSurvive(level, absolute) && lastPhase.getLightEmission(level, absolute) == 15,
                "A supported rescue beacon did not provide level-15 light");
        helper.runAfterDelay(RescueFlare.PHASE_TICKS + 3, () -> {
            helper.assertTrue(level.getBlockState(absolute).isAir(), "Rescue beacon persisted beyond its final phase");
            helper.succeed();
        });
    }
}
