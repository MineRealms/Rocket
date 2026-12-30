package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.environment.HabitatBlocks;
import cn.minerealms.ImmersiveAstra.environment.HabitatController;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.UUID;

public final class RoomTest {
    private final ServerLevel world;
    private final ServerPlayer player;
    private final LinkedHashMap<BlockPos, BlockState> before = new LinkedHashMap<>();

    private RoomTest(ServerLevel world, ServerPlayer player) {
        this.world = world;
        this.player = player;
    }

    public static void run(ServerLevel world, ServerPlayer player, BlockPos site) throws Exception {
        var test = new RoomTest(world, player);
        var old = player.position();
        try {
            test.exercise(site);
        } finally {
            player.setPos(old);
            test.before.forEach((pos, state) -> world.setBlock(pos, state, 3));
            RoomClimate.tick(world);
        }
    }

    private void put(BlockPos pos, BlockState state) {
        before.putIfAbsent(pos, world.getBlockState(pos));
        world.setBlock(pos, state, 3);
    }

    private HabitatController machine(BlockPos pos, Block block, Direction facing) {
        var state = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
        put(pos, state);
        block.setPlacedBy(world, pos, state, player, ItemStack.EMPTY);
        return (HabitatController) world.getBlockEntity(pos);
    }

    private static Object field(HabitatController tile, String name) throws Exception {
        var field = HabitatController.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(tile);
    }

    private static void supply(HabitatController tile, int power, int oxygen) throws Exception {
        var battery = field(tile, "battery");
        battery.getClass().getSuperclass().getMethod("receiveEnergy", int.class, boolean.class)
                .invoke(battery, power, false);
        if (oxygen == 0) return;
        var tank = field(tile, "oxygen");
        String root = "com.gregtechceu.gtceu.";
        Class<?> table;
        try {
            table = Class.forName(root + "common.data.GTMaterials");
        } catch (ClassNotFoundException missing) {
            table = Class.forName(root + "data.material.GTMaterials");
        }
        var material = table.getField("Oxygen").get(null);
        var stack = material.getClass().getMethod("getFluid", int.class).invoke(material, oxygen);
        for (var method : tank.getClass().getSuperclass().getMethods()) {
            if (!method.getName().equals("fill") || method.getParameterCount() != 2
                    || !method.getParameterTypes()[0].isInstance(stack)) continue;
            var execute = java.util.Arrays.stream(method.getParameterTypes()[1].getEnumConstants())
                    .filter(e -> e.toString().equals("EXECUTE")).findFirst().orElseThrow();
            require((int) method.invoke(tank, stack, execute) == oxygen, "Oxygen insertion");
            return;
        }
        throw new AssertionError("Missing fluid handler");
    }

    private CompoundTag read(BlockPos pos) {
        player.setPos(Vec3.atBottomCenterOf(pos));
        var tag = new CompoundTag();
        RoomClimate.describe(player, tag);
        return tag.getCompound("room");
    }

    private void toggle(String action) {
        RoomClimate.action(player, "room_" + action);
    }

    private static void require(boolean passed, Object message) {
        if (!passed) throw new AssertionError("IA_ROOM " + message);
    }

    private void reload(HabitatController first, HabitatController second) throws Exception {
        var type = Class.forName("cn.minerealms.ImmersiveAstra.environment.RoomData");
        var of = type.getDeclaredMethod("of", ServerLevel.class);
        var load = type.getDeclaredMethod("load", CompoundTag.class);
        of.setAccessible(true);
        load.setAccessible(true);
        Object rooms = of.invoke(null, world);
        var save = rooms.getClass().getDeclaredMethod("save", CompoundTag.class);
        save.setAccessible(true);
        var tag = (CompoundTag) save.invoke(rooms, new CompoundTag());
        var restored = (net.minecraft.world.level.saveddata.SavedData) load.invoke(null, tag);
        var data = world.getDataStorage();
        var set = data.getClass().getDeclaredMethod("set", String.class, net.minecraft.world.level.saveddata.SavedData.class);
        set.setAccessible(true);
        set.invoke(data, "ia_rooms", restored);
        first.onLoad();
        second.onLoad();
    }

    private void exercise(BlockPos site) throws Exception {
        var left = site.west(2);
        var right = site.east(2);
        var port = site.west(4);
        for (int x = -4; x <= 4; x++) {
            for (int y = -1; y <= 3; y++) {
                for (int z = -2; z <= 2; z++) {
                    boolean wall = x == 0 || Math.abs(x) == 4 || Math.abs(z) == 2 || y == -1 || y == 3;
                    put(site.offset(x, y, z), (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
                }
            }
        }
        var door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        put(site, door);
        put(site.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        var first = machine(port, HabitatBlocks.SHELTER.get(), Direction.EAST);
        var second = machine(site.east(4), HabitatBlocks.GREENHOUSE.get(), Direction.WEST);
        supply(first, 18000, 160);
        RoomClimate.tick(world);
        for (int i = 0; i < 8; i++) RoomClimate.tick(world);
        var a = read(left);
        var b = read(right);
        require(a.getBoolean("breathable") && a.getInt("volume") == 27 && a.getInt("oxygen") == 19
                && a.getInt("air") == 124 && a.getInt("power") == 12600, a);
        require(!b.getBoolean("breathable") && !a.getUUID("id").equals(b.getUUID("id")), b);
        var sample = new IndustryMap.Site(player.getUUID(), left);
        sample.record(true, false, 32768L, 8);
        sample.record(true, false, 32768L, 6);
        sample.record(true, true, 32768L, 16);
        sample.acidBatches = 3;
        EcoGrid.source(world, sample, false);
        require(RoomClimate.intercept(world, left, "acid", 1), "Indoor source");
        require(read(left).getInt("dust") == 62 && read(left).getInt("heat") == 10, read(left));
        require(!Habitats.sample(world, left).breathable(), "Outdoor fallback");
        read(left);
        toggle("vent");
        put(port.above(), Blocks.COPPER_BLOCK.defaultBlockState());
        put(port.above(2), Blocks.COPPER_BLOCK.defaultBlockState());
        put(port.above(3), Blocks.COPPER_BLOCK.defaultBlockState());
        put(port.above(4), HabitatBlocks.PYLON.get().defaultBlockState());
        put(port.above(5), Blocks.AIR.defaultBlockState());
        int previous = EcoGrid.surface(world, port, "dust");
        RoomClimate.tick(world);
        a = read(left);
        require(a.getInt("flow") == 23 && a.getInt("dust") == 54 && a.getInt("heat") == 2
                && a.getInt("acid") == 0 && a.getBoolean("breathable"), a);
        require(EcoGrid.surface(world, port, "dust") == previous + 8, "Surface exhaust");
        put(port.above(4), Blocks.AIR.defaultBlockState());
        RoomClimate.tick(world);
        require(read(left).getInt("flow") == 0 && read(left).getInt("dust") == 54, "Missing outlet");
        toggle("enable");
        put(site, door.setValue(DoorBlock.OPEN, true));
        put(site.above(), door.setValue(DoorBlock.OPEN, true).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        RoomClimate.tick(world);
        a = read(left);
        b = read(right);
        require(a.getInt("volume") == 56 && a.getUUID("id").equals(b.getUUID("id"))
                && a.getInt("dust") == 54 && a.getInt("heat") == 2, a + " " + b);
        put(site, door);
        put(site.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        RoomClimate.tick(world);
        a = read(left);
        b = read(right);
        require(a.getInt("volume") == 27 && !a.getUUID("id").equals(b.getUUID("id"))
                && a.getInt("dust") + b.getInt("dust") == 54
                && a.getInt("heat") + b.getInt("heat") == 2, a + " " + b);
        reload(first, second);
        var restored = read(right);
        require(!restored.getBoolean("breathable") && restored.getInt("heat") == b.getInt("heat")
                && restored.getInt("dust") == b.getInt("dust") && restored.getUUID("id").equals(b.getUUID("id")),
                "Unverified restored room " + restored);
        RoomClimate.tick(world);
        require(read(left).getInt("dust") + read(right).getInt("dust") == 54, "Reloaded inventory");
        toggle("exchange");
        supply(second, 900, 12);
        RoomClimate.tick(world);
        require(read(right).getInt("power") == 0 && read(right).getInt("air") == 0, "Input debit");
        RoomClimate.tick(world);
        require(read(right).getString("status").equals("ia.room.power"), read(right));
        supply(second, 15000, 0);
        RoomClimate.tick(world);
        require(read(right).getString("status").equals("ia.room.air"), read(right));
        supply(second, 0, 120);
        RoomClimate.tick(world);
        require(read(right).getString("status").equals("ia.room.running"), read(right));
        var line = site.east(6);
        put(line.west(), Blocks.COPPER_BLOCK.defaultBlockState());
        require(RoomClimate.recover(world, line, UUID.randomUUID(), 8, false) == 0, "Foreign access");
        int amount = RoomClimate.recover(world, line, player.getUUID(), 8, true);
        require(amount > 0 && amount == RoomClimate.recover(world, line, player.getUUID(), 8, false), "Heat recovery");
        player.setPos(Vec3.atBottomCenterOf(site.east(20)));
        toggle("enable");
        require(read(right).getBoolean("enabled"), "Remote access");
        put(right.above(3), Blocks.AIR.defaultBlockState());
        RoomClimate.tick(world);
        require(!read(right).getBoolean("sealed"), "Open roof");
        System.out.println("IA_ROOM_OK " + a + " " + b + " recovered=" + amount);
    }
}
