package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.HabitatBlocks;
import cn.minerealms.ImmersiveAstra.environment.HabitatController;
import cn.minerealms.ImmersiveAstra.environment.HabitatEcology;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather;
import cn.minerealms.ImmersiveAstra.space.SpaceEnvironment;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Temporary dedicated-server probe. Advance observation time without changing the server clock. */
public final class BiosphereTest {
    private final ServerLevel mars;
    private final ServerPlayer player;
    private final LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();

    private BiosphereTest(ServerLevel mars, ServerPlayer player) {
        this.mars = mars;
        this.player = player;
    }

    public static void run(ServerLevel world, ServerPlayer player, BlockPos site) throws Exception {
        var mars = world.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("gcyr:mars")));
        require(mars != null && Habitats.isMars(mars), "Mars server level");
        var test = new BiosphereTest(mars, player);
        var initial = player.position();
        boolean changeDimension = player.serverLevel() != mars;
        boolean grant = !player.hasPermissions(2);
        var players = world.getServer().getPlayerList();
        var profile = player.getGameProfile();
        var saved = player.getInventory().items.stream().map(ItemStack::copy).toList();
        var data = BiosphereData.of(mars);
        var snapshot = data.write(new CompoundTag());
        try {
            var nearby = mars.findClosestBiome3d(biome -> biome.unwrapKey()
                    .map(key -> key.location().getPath().equals("martian_wastelands")).orElse(false),
                    site.atY(80), 4096, 64, 64);
            var point = nearby == null ? site : nearby.getFirst();
            int localX = point.getX() & 63;
            int roomOffset = localX < 16 ? 16 : localX > 47 ? 47 : localX;
            var origin = new BlockPos((point.getX() & ~63) + roomOffset, 0, point.getZ());
            var anchor = test.surface(origin);
            if (changeDimension)
                player.teleportTo(mars, anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5, 0, 0);
            else player.setPos(Vec3.atBottomCenterOf(anchor));
            require(player.serverLevel() == mars, "Player transfer");
            if (grant) {
                var blocked = Biosphere.action(player, "bio_enable");
                require(blocked.getContents() instanceof TranslatableContents translation
                        && translation.getKey().equals("ia.biosphere.denied"), "Non-OP " + blocked);
                players.op(profile);
            }
            player.getInventory().items.clear();
            test.exercise(data, anchor);
        } finally {
            if (grant) players.deop(profile);
            if (changeDimension)
                player.teleportTo(world, initial.x, initial.y, initial.z, player.getYRot(), player.getXRot());
            else player.setPos(initial);
            for (int i = 0; i < saved.size(); i++) player.getInventory().items.set(i, saved.get(i));
            player.getInventory().setChanged();
            data.plots.clear();
            data.read(snapshot);
            data.setDirty();
            test.before.forEach((pos, state) -> mars.setBlock(pos, state, 3));
            RoomClimate.tick(mars);
        }
    }

    private static void require(boolean ok, Object reason) {
        if (!ok) throw new AssertionError("IA_BIOSPHERE " + reason);
    }

    private BlockPos surface(BlockPos origin) {
        int top = mars.getMinBuildHeight();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var pos = origin.offset(x, 0, z);
            mars.getChunkAt(pos);
            top = Math.max(top, mars.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()));
        }
        return origin.atY(top + 3);
    }

    private void put(BlockPos pos, BlockState state) {
        mars.getChunkAt(pos);
        before.putIfAbsent(pos, mars.getBlockState(pos));
        require(mars.setBlock(pos, state, 3) || mars.getBlockState(pos) == state, "Placement " + pos);
    }

    private void item(int slot, String name, int count) {
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("immersiveastra:" + name));
        require(item != net.minecraft.world.item.Items.AIR, name);
        player.getInventory().items.set(slot, new ItemStack(item, count));
    }

    private void action(String name) {
        var message = Biosphere.action(player, "bio_" + name);
        require(message.getContents() instanceof TranslatableContents translation
                && translation.getKey().equals("ia.biosphere.done"), name + " " + message);
    }

    private HabitatController machine(BlockPos pos, Block block) {
        var state = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.EAST);
        put(pos, state);
        block.setPlacedBy(mars, pos, state, player, ItemStack.EMPTY);
        var tile = (HabitatController) mars.getBlockEntity(pos);
        // NeoForge queues new block entities for the next tick. This probe executes in one server tick.
        tile.onLoad();
        return tile;
    }

    private static Object field(HabitatController tile, String name) throws Exception {
        var field = HabitatController.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(tile);
    }

    private static void fill(HabitatController tile, String tankName, Object stack) throws Exception {
        var tank = field(tile, tankName);
        for (var method : tank.getClass().getSuperclass().getMethods()) {
            if (!method.getName().equals("fill") || method.getParameterCount() != 2) continue;
            var execute = method.getParameterTypes()[1].getEnumConstants()[0];
            require((int) method.invoke(tank, stack, execute) == 12000, tankName);
            return;
        }
        throw new AssertionError(tankName);
    }

    private void supply(HabitatController tile) throws Exception {
        var battery = field(tile, "battery");
        var receive = battery.getClass().getSuperclass().getMethod("receiveEnergy", int.class, boolean.class);
        for (int i = 0; i < 6; i++) receive.invoke(battery, 64000, false);
        fill(tile, "oxygen", fluid("Oxygen"));
        fill(tile, "water", fluid("DistilledWater"));
    }

    private static Object fluid(String name) throws Exception {
        String root = "com.gregtechceu.gtceu.";
        Class<?> table;
        try {
            table = Class.forName(root + "common.data.GTMaterials");
        } catch (ClassNotFoundException missing) {
            table = Class.forName(root + "data.material.GTMaterials");
        }
        var material = table.getField(name).get(null);
        return material.getClass().getMethod("getFluid", int.class).invoke(material, 12000);
    }

    private HabitatController field(BlockPos pos, Block block, int radius) throws Exception {
        for (var face : Direction.Plane.HORIZONTAL) put(pos.relative(face, radius - 2), HabitatBlocks.PYLON.get().defaultBlockState());
        var tile = machine(pos, block);
        supply(tile);
        var cycle = HabitatController.class.getDeclaredMethod("cycle", ServerLevel.class, long.class);
        cycle.setAccessible(true);
        for (int i = 0; i < 10; i++) cycle.invoke(tile, mars, mars.getGameTime() + i * 20);
        return tile;
    }

    private void greenhouse(BlockPos pos) throws Exception {
        for (int x = -2; x <= 2; x++) for (int y = -1; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            var cell = pos.offset(x, y, z);
            boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 2;
            put(cell, (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        var tile = machine(pos.west(2), HabitatBlocks.GREENHOUSE.get());
        supply(tile);
        var bed = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:martian_hydroponic_bed"));
        put(pos.east().below(), bed.defaultBlockState());
        cn.minerealms.ImmersiveAstra.frontier.agriculture.MartianAgriculture.irrigateBed(mars, pos.east().below(), 1000);
        var crop = (CropBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveastra:martian_lantern_crop"));
        put(pos.east(), crop.getStateForAge(crop.getMaxAge()));
        for (int i = 0; i < 10; i++) RoomClimate.tick(mars);
        player.setPos(Vec3.atBottomCenterOf(pos));
        require(Habitats.sample(mars, pos).growing(), "Greenhouse climate " + Habitats.sample(mars, pos));
        require(crop.isMaxAge(mars.getBlockState(pos.east())), "Mature crop " + mars.getBlockState(pos.east()));
        require(cn.minerealms.ImmersiveAstra.environment.HabitatExports.supports(player, pos.east(),
                HabitatController.Kind.GREENHOUSE), "Greenhouse ownership " + Habitats.local(mars, pos.east()));
        item(0, "martian_lantern_seeds", 8);
        action("seed");
        require(player.getInventory().items.get(0).isEmpty(), "Seed debit");
    }

    private void garden(BlockPos anchor) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var pos = anchor.offset(x, 0, z);
            put(pos.below(), Blocks.STONE.defaultBlockState());
            put(pos, Blocks.AIR.defaultBlockState());
            put(pos.above(), Blocks.AIR.defaultBlockState());
        }
        put(anchor.east().below(), Blocks.FARMLAND.defaultBlockState());
        put(anchor.east(), ((CropBlock) Blocks.WHEAT).getStateForAge(2));
        put(anchor.west().below(), Blocks.WATER.defaultBlockState());
        require(mars.getBlockState(anchor.west().below()).is(Blocks.WATER), "Water froze");
    }

    private void exercise(BiosphereData data, BlockPos anchor) throws Exception {
        data.plots.clear();
        data.enabled = false;
        data.paused = false;
        data.baseline = 0;
        var biome = mars.getBiome(anchor).unwrapKey().orElseThrow().location();
        var crop = anchor.east();
        require(!Habitats.sample(mars, anchor).breathable() && !HabitatEcology.canGrow(mars, crop), "Pristine Mars");
        greenhouse(anchor.west(10));
        var plot = data.at(anchor);
        require(plot != null && plot.seeds == 4 && plot.stage() == 1, "Seed bank");
        player.setPos(Vec3.atBottomCenterOf(anchor));
        item(1, "magnetic_shield_pack", 1);
        item(2, "krypton_cell", 1);
        item(3, "maintenance_kit", 1);
        Biosphere.action(player, "bio_orbit");
        require(plot.orbit == 0 && player.getInventory().items.get(1).getCount() == 1, "No running field");
        var oasis = field(anchor.east(4), HabitatBlocks.OASIS.get(), 24);
        var district = field(anchor.east(6), HabitatBlocks.DISTRICT.get(), 48);
        action("orbit");
        require(plot.orbit == 1800 && Biosphere.liquid(mars, anchor), "Orbit");
        garden(anchor);
        for (int i = 0; i < 40; i++) Biosphere.observe(mars, plot, 1, false);
        require(plot.seconds == 0, "Artificial air counted as a trial");
        put(oasis.getBlockPos(), Blocks.AIR.defaultBlockState());
        put(district.getBlockPos(), Blocks.AIR.defaultBlockState());
        require(Habitats.local(mars, anchor) == null && Habitats.sample(mars, anchor).growing(), "Outdoor air");
        require(HabitatEcology.canGrow(mars, crop), "Outdoor crops");
        var farm = crop.below();
        mars.getBlockState(farm).randomTick(mars, farm, mars.random);
        require(mars.getBlockState(farm).getValue(FarmBlock.MOISTURE) == 7, "Farmland hydration");
        var wheat = (CropBlock) Blocks.WHEAT;
        wheat.performBonemeal(mars, mars.random, crop, mars.getBlockState(crop));
        require(wheat.getAge(mars.getBlockState(crop)) > 2, "Wheat growth");
        var watered = mars.getBlockState(anchor.west().below());
        require(SpaceEnvironment.climateState(mars, anchor.west().below(), watered).is(Blocks.WATER), "Freezing");
        var now = mars.getGameTime() / 20;
        for (int i = 0; i < BiosphereStore.CYCLE; i++) {
            Biosphere.observe(mars, plot, 1, PlanetWeather.inMarsStorm(mars.getSeed(), now + i));
        }
        require(plot.certified && plot.storm && Biosphere.wildlife(mars, anchor), "Weather cycle");
        plot.orbit = 0;
        require(Habitats.sample(mars, anchor).growing(), "Maintenance-free outdoor air");
        EcoGrid.emitSurface(mars, anchor, player.getUUID(), "dust", 45);
        require(!Habitats.sample(mars, anchor).breathable(), "Dust exposure");
        EcoGrid.remove(mars, anchor, "dust", 45, false);
        require(Habitats.sample(mars, anchor).breathable(), "Dust removal");
        action("enable");
        action("vote");
        item(4, "heavy_elevator_rail_laminate", 2);
        Biosphere.action(player, "bio_supply");
        require(plot.batches == 0 && player.getInventory().items.get(4).getCount() == 2, "Rejected batch");
        field(anchor.east(6), HabitatBlocks.DISTRICT.get(), 48);
        action("supply");
        require(plot.batches == 1 && player.getInventory().items.get(4).getCount() == 1, "Delivered batch");
        require(!Biosphere.settle(mars, data), "Single-site progress");
        var remote = surface(anchor.east(128));
        var second = new BiosphereStore.Plot(remote, UUID.randomUUID(), false);
        second.certified = second.storm = second.vote = true;
        second.seconds = BiosphereStore.CYCLE;
        second.seeds = 8;
        second.cover = second.fertility = 100;
        second.batches = 1;
        data.plots.put(BiosphereStore.key(remote), second);
        garden(remote);
        require(Habitats.sample(mars, remote).growing(), "Remote air " + remote);
        require(Biosphere.liquid(mars, remote.west().below()), "Remote water " + remote);
        require(Habitats.sample(mars, remote.east()).growing(), "Remote crops " + remote);
        action("pause");
        require(!Biosphere.settle(mars, data), "Pause");
        action("pause");
        require(Biosphere.settle(mars, data) && data.baseline == 10 && plot.batches == 0 && second.batches == 0,
                "Paired delivery");
        require(!Biosphere.settle(mars, data), "Duplicate progress");
        var peer = new BiosphereStore.Plot(remote, plot.owner, false);
        peer.read(second.write());
        peer.batches = plot.batches = 1;
        data.plots.put(BiosphereStore.key(remote), peer);
        require(!Biosphere.settle(mars, data) && data.baseline == 10, "Same owner on dedicated server");
        data.plots.put(BiosphereStore.key(remote), second);
        plot.batches = 0;
        var reloaded = new BiosphereData();
        reloaded.read(data.write(new CompoundTag()));
        require(reloaded.baseline == 10 && reloaded.at(anchor).certified && reloaded.at(remote).vote, "Reload");
        var protectedSite = anchor.west(64);
        mars.getChunkAt(protectedSite);
        player.setPos(Vec3.atBottomCenterOf(protectedSite));
        action("protect");
        plot.batches = second.batches = 9;
        for (int round = 0; round < 9; round++) require(Biosphere.settle(mars, data), "Global round " + round);
        var wild = anchor.south(128);
        mars.getChunkAt(wild);
        var exposed = mars.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wild);
        require(data.baseline == 100 && Habitats.sample(mars, exposed).growing()
                && Biosphere.stage(mars, exposed) == 4, "Planetary climate");
        require(Biosphere.baseline(mars, protectedSite) == 0 && !Habitats.sample(mars, protectedSite).breathable(),
                "Protected climate");
        player.setPos(Vec3.atBottomCenterOf(anchor));
        action("pause");
        action("revert");
        require(data.baseline == 90 && !Habitats.sample(mars, exposed).breathable(), "Rollback");
        System.out.println("IA_BIOSPHERE_OK biome=" + biome + " site=" + anchor + " soil=" + mars.getBlockState(farm)
                + " wheat=" + mars.getBlockState(crop) + " cycle=" + plot.seconds + " persisted=" + reloaded.baseline
                + " global=100 protected=true revert=" + data.baseline);
    }
}
