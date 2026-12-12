package cn.minerealms.ImmersiveAstra.elevator;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashMap;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class ElevatorRegression {
    private static final UUID OWNER = UUID.nameUUIDFromBytes("Astra elevator regression".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    private static final BlockPos STANDARD = new BlockPos(2048, 81, 2048);
    private static final BlockPos HEAVY = new BlockPos(2048, 81, 4096);
    private static StationData.Station standard, heavy;
    private static BlockPos obstruction;
    private static int stage, repairAt;

    public static boolean done() { return stage == 3; }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event) {
        var server = event.getServer();
        if (!"faults".equals(System.getProperty("astra.loop.stage")) || event.phase != TickEvent.Phase.END
                || done() || server.getTickCount() < 320) return;
        try {
            var ground = server.overworld();
            var orbit = server.getLevel(StationService.host(server));
            if (orbit == null) throw new IllegalStateException("No station dimension");
            if (stage == 0) {
                setup(server, ground, orbit);
                stage = 1;
            } else if (stage == 1 && obstruction.equals(HeavyElevatorConstruction.obstruction(orbit, heavy))) {
                check(!HeavyElevatorConstruction.complete(orbit, heavy), "mismatched block was not counted as built");
                check(orbit.getBlockState(obstruction).is(Blocks.DIAMOND_BLOCK), "builder did not replace the obstruction");
                ground.removeBlock(HEAVY, false);
                orbit.removeBlock(obstruction, false);
                repairAt = server.getTickCount() + 40;
                stage = 2;
                LogUtils.getLogger().info("ASTRA_ELEVATOR_REGRESSION BLOCKED {}", obstruction);
            } else if (stage == 2 && server.getTickCount() >= repairAt) {
                check(HeavyElevatorConstruction.delivered(ground, heavy) == HeavyElevatorConstruction.PRICE, "construction funding survived removed ground controller");
                if (server.getTickCount() == repairAt) placeController(ground, HEAVY, true);
                check(StationData.get(server).reserveElevator(OWNER, HEAVY, true).id.equals(heavy.id), "rebuild retained route identity");
                if (HeavyElevatorConstruction.complete(orbit, standard) && HeavyElevatorConstruction.complete(orbit, heavy)) {
                    check(standard.status == StationData.Status.READY && heavy.status == StationData.Status.READY, "both routes auto-commissioned");
                    var heavyTerminal = (ElevatorTerminalMachine) MetaMachine.getMachine(orbit,
                            ElevatorTerminalLayout.orbitalController(heavy.anchor(), true));
                    check(heavyTerminal.relayActive(), "native GT orbital terminal is formed and enabled");
                    check(!orbit.getBlockState(obstruction).isAir(), "cleared pressure deck cell was built");
                    stage = 3;
                    LogUtils.getLogger().info("ASTRA_ELEVATOR_REGRESSION PASS UV+heavy formed, casings retained, obstruction repaired");
                }
            }
            check(server.getTickCount() < 9000, "elevator regression timed out: " + stage + " standard="
                    + HeavyElevatorConstruction.progress(orbit, standard) + " heavy=" + HeavyElevatorConstruction.progress(orbit, heavy));
        } catch (Throwable error) {
            LogUtils.getLogger().error("ASTRA_ELEVATOR_REGRESSION FAIL", error);
            server.halt(false);
        }
    }

    private static void setup(MinecraftServer server, ServerLevel ground, ServerLevel orbit) throws Exception {
        placeController(ground, STANDARD, false);
        placeController(ground, HEAVY, true);
        var routes = StationData.get(server);
        standard = routes.reserveElevator(OWNER, STANDARD, false);
        heavy = routes.reserveElevator(OWNER, HEAVY, true);
        var standardPlayer = actor(server, ground);
        var layout = ElevatorTerminalLayout.ORBIT;
        var counts = new LinkedHashMap<Item, Integer>();
        for (int z = 0; z < layout.depth; z++) for (int y = 0; y < layout.height; y++) for (int x = 0; x < layout.width; x++) {
            var material = switch (layout.symbol(x, y, z)) {
                case 'S' -> ElevatorTerminals.orbitalControllerBlock(false);
                case 'C' -> GTBlocks.CASING_STEEL_SOLID.get();
                case 'P', 'R' -> GTBlocks.CASING_STAINLESS_CLEAN.get();
                default -> Blocks.AIR;
            };
            if (material != Blocks.AIR) counts.merge(material.asItem(), 1, Integer::sum);
        }
        for (var entry : counts.entrySet()) stock(standardPlayer, entry.getKey(), entry.getValue());
        check(HeavyElevatorConstruction.commissionStandard(ground, standard, standardPlayer), "paid UV commissioning");
        check(standardPlayer.getInventory().items.stream().allMatch(ItemStack::isEmpty), "standard blueprint materials consumed once");
        var heavyPlayer = actor(server, orbit);
        stock(heavyPlayer, HeavyElevatorConstruction.casingItem(), HeavyElevatorConstruction.PRICE);
        check(HeavyElevatorConstruction.request(orbit, heavy, heavyPlayer), "paid assembly of heavy route");
        var plan = Class.forName(HeavyElevatorConstruction.class.getName() + "$Plans").getDeclaredField("ORBITAL");
        plan.setAccessible(true);
        var first = ((java.util.List<?>) plan.get(null)).get(0);
        var placements = first.getClass().getDeclaredField("placements");
        placements.setAccessible(true);
        int cell = ((int[]) placements.get(first))[0];
        obstruction = heavy.anchor().offset((byte)cell, (byte)(cell >>> 8), (byte)(cell >>> 16));
        orbit.getChunkAt(obstruction);
        orbit.setBlockAndUpdate(obstruction, Blocks.DIAMOND_BLOCK.defaultBlockState());

        var history = HvProgramData.get(server);
        for (int index = 0; index < 4100; index++) {
            history.create(OWNER, UUID.randomUUID(), HvVehicle.P01, ground.dimension(), STANDARD).active = false;
        }
        check(history.capacity() && history.missions().size() >= 4100, "historical flights no longer occupy active capacity");
        LogUtils.getLogger().info("ASTRA_ELEVATOR_REGRESSION PASS active capacity with 4100 historical flights");
    }

    private static ServerPlayer actor(MinecraftServer server, ServerLevel level) {
        return new ServerPlayer(server, level, new GameProfile(OWNER, "Astra elevator verifier")) {
            @Override public void displayClientMessage(Component component, boolean overlay) { }
        };
    }

    private static void stock(ServerPlayer player, Item item, int count) {
        while (count > 0) {
            int amount = Math.min(item.getMaxStackSize(), count);
            check(player.getInventory().add(new ItemStack(item, amount)), "inventory room for terminal materials");
            count -= amount;
        }
    }

    private static void placeController(ServerLevel level, BlockPos pos, boolean heavy) {
        level.getChunkAt(pos);
        var key = net.minecraft.resources.ResourceLocation.parse("immersiveastra:"
                + (heavy ? "heavy_" : "") + "space_elevator_ground_terminal");
        Block block = ForgeRegistries.BLOCKS.getValue(key);
        check(block != null && block != Blocks.AIR, "loaded GT elevator controller " + key);
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var machine = MetaMachine.getMachine(level, pos);
        check(machine instanceof ElevatorTerminalMachine, "native GT ground controller placed");
        machine.setFrontFacing(Direction.NORTH);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
