package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class PadHatchFixture {
    private record Move(HvGroundMachine pad, BlockPos from, BlockPos to, Block hatch, Block casing) {}
    private static List<Move> pads;
    private static int step;
    private static boolean finished;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (!"hatches".equals(System.getProperty("astra.loop.stage")) || event.phase != TickEvent.Phase.END
                || finished || event.getServer().getTickCount() < 45) return;
        var level = event.getServer().overworld();
        try {
            if (event.getServer().getTickCount() > 400) throw new IllegalStateException("pad hatch fixture timed out at " + step);
            switch (step) {
                case 0 -> {
                    pads = List.of(build(level, new BlockPos(112, 81, 128), HvVehicle.C20),
                            build(level, new BlockPos(224, 81, 128), HvVehicle.H40));
                    step++;
                }
                case 1 -> {
                    if (pads.stream().anyMatch(move -> move.pad.pad() == null || !move.pad.pad().active())) return;
                    for (var move : pads) {
                        check(move.pad.pad().hatchClearance().size() == 5, "all installed ports synced");
                        check(reserves(move, move.from) && !reserves(move, move.to), "only occupied positions have a cutout");
                        level.setBlockAndUpdate(move.from, move.casing.defaultBlockState());
                    }
                    step++;
                }
                case 2 -> {
                    if (pads.stream().anyMatch(move -> move.pad.isFormed() || move.pad.pad().active())) return;
                    for (var move : pads) {
                        level.setBlockAndUpdate(move.to, move.hatch.defaultBlockState());
                        LoopFacility.facing(MetaMachine.getMachine(level, move.to), Direction.NORTH);
                        LoopFacility.form(move.pad);
                    }
                    step++;
                }
                case 3 -> {
                    if (pads.stream().anyMatch(move -> !move.pad.isFormed() || !move.pad.pad().active()
                            || !reserves(move, move.to))) return;
                    for (var move : pads) {
                        check(!reserves(move, move.from) && move.pad.pad().hatchClearance().size() == 5,
                                "new position published and old cutout removed");
                        check(move.pad.energy().getPos().equals(move.to), "controller uses the actual moved power hatch");
                        var snapshot = move.pad.pad().saveWithoutId(new CompoundTag());
                        var restored = HvEntities.PAD.get().create(level);
                        restored.load(snapshot);
                        check(restored.hatchClearance().equals(move.pad.pad().hatchClearance()),
                                "the server snapshot survives save/load");
                        LogUtils.getLogger().info("PAD HATCHES swapped {} from {} to {}", move.pad.vehicle(), move.from, move.to);
                    }
                    finished = true;
                    LogUtils.getLogger().info("PAD HATCHES PASS relocation invalidation reformation snapshot LP-2 LP-3");
                    event.getServer().halt(false);
                }
                default -> throw new IllegalStateException("Unknown pad hatch fixture phase");
            }
        } catch (Exception error) {
            finished = true;
            LogUtils.getLogger().error("PAD HATCHES FAIL", error);
            event.getServer().halt(false);
        }
    }

    private static Move build(ServerLevel level, BlockPos host, HvVehicle vehicle) {
        var pad = LoopPad.setupPad(level, host, vehicle, false);
        LoopFacility.form(pad);
        check(pad.isFormed(), "valid GT launch pad: " + vehicle);
        var available = pad.layout().cells().stream().filter(cell -> cell.symbol() == 'H').findFirst().orElseThrow();
        var hatch = pad.energy();
        var casing = vehicle == HvVehicle.H40 ? GTBlocks.CASING_TUNGSTENSTEEL_ROBUST.get()
                : GTBlocks.CASING_STEEL_SOLID.get();
        return new Move(pad, hatch.getPos(), pad.world(available.x(), available.y(), available.z()),
                hatch.getDefinition().getBlock(), casing);
    }

    private static boolean reserves(Move move, BlockPos pos) {
        return move.pad.pad().hatchClearance().stream().anyMatch(box -> box.contains(Vec3.atCenterOf(pos)));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
