package qa.planet;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** QA fixtures loaded only by planet-client.gradle in a disposable world. */
@EventBusSubscriber(modid = "gcyr")
public final class PlanetClientStage {
    private static boolean started;
    private static Entity tank, fighter;
    private static BlockPos core;

    private PlanetClientStage() {}

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        if (!Boolean.getBoolean("ia.planet.clientQa")) return;
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        var root = Commands.literal("planetqa").requires(source -> source.hasPermission(4));
        for (String scene : new String[]{"gallery", "ocean", "exchange", "desk", "vault", "tank", "fighter"})
            root.then(Commands.literal(scene).executes(context -> {
                try {
                    scene(context.getSource().getPlayerOrException(), scene);
                    return 1;
                } catch (Exception failure) {
                    failure.printStackTrace();
                    context.getSource().sendFailure(Component.literal(failure.toString()));
                    return 0;
                }
            }));
        dispatcher.register(root);
    }

    @SubscribeEvent
    public static void start(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (started || !Boolean.getBoolean("ia.planet.clientQa") || server.isDedicatedServer()
                || server.getPlayerCount() != 1) return;
        var player = server.getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 80) return;
        started = true;
        try {
            player.setGameMode(GameType.CREATIVE);
            scene(player, "gallery");
            System.out.println("PLANET_CLIENT_QA_READY " + player.position());
        } catch (Exception failure) {
            failure.printStackTrace();
            System.out.println("PLANET_CLIENT_QA_FAILED");
        }
    }

    private static void scene(ServerPlayer player, String scene) {
        player.stopRiding();
        player.closeContainer();
        switch (scene) {
            case "gallery" -> gallery(player);
            case "ocean" -> ocean(player);
            case "exchange" -> exchange(player);
            case "desk" -> terminal(player, false);
            case "vault" -> terminal(player, true);
            case "tank", "fighter" -> {
                Entity vehicle = scene.equals("tank") ? tank : fighter;
                if (vehicle == null || vehicle.isRemoved()) {
                    gallery(player);
                    vehicle = scene.equals("tank") ? tank : fighter;
                }
                player.teleportTo((ServerLevel)vehicle.level(), vehicle.getX(), vehicle.getY() + 1,
                        vehicle.getZ(), 0, 0);
                player.startRiding(vehicle, true);
            }
            default -> throw new IllegalArgumentException(scene);
        }
        System.out.println("PLANET_CLIENT_SCENE " + scene + " " + player.level().dimension().location()
                + " " + player.position());
    }

    private static ServerLevel world(ServerPlayer player, String id) {
        var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                ResourceLocation.parse(id));
        var level = player.server.getLevel(key);
        if (level == null) throw new IllegalStateException("Missing dimension " + id);
        level.setDayTime(6000);
        return level;
    }

    private static void floor(ServerLevel level, BlockPos from, BlockPos to) {
        for (var position : BlockPos.betweenClosed(from, to)) {
            level.getChunkAt(position);
            level.setBlock(position, ((position.getX() % 6 == 0 || position.getZ() % 6 == 0)
                    ? Blocks.SMOOTH_STONE : Blocks.LIGHT_GRAY_CONCRETE).defaultBlockState(), 3);
        }
    }

    private static Entity spawn(ServerLevel level, String id, double x, double y, double z) {
        var entity = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(id)).orElseThrow().create(level);
        if (entity == null) throw new IllegalStateException("Cannot create " + id);
        entity.moveTo(x, y, z, 180, 0);
        entity.setInvulnerable(true);
        entity.addTag("planet_client_qa");
        if (entity instanceof Mob mob) {
            mob.setPersistenceRequired();
            mob.setNoAi(true);
        }
        if (!level.addFreshEntity(entity)) throw new IllegalStateException("Spawn rejected " + id);
        return entity;
    }

    private static void gallery(ServerPlayer player) {
        var level = world(player, "minecraft:overworld");
        floor(level, new BlockPos(0, 179, 0), new BlockPos(48, 179, 48));
        level.getEntities((Entity)null, new AABB(0, 179, 0, 49, 200, 49),
                entity -> entity.getTags().contains("planet_client_qa")).forEach(Entity::discard);
        String[] residents = {"proxima_ant_grower", "proxima_ant_scout", "proxima_ant_watch", "proxima_ant_queen",
                "proxima_fungal_guard", "proxima_fungal_king", "interstellar_trader", "exchange_guard",
                "ceres_black_marketeer", "interstellar_raider", "elite_interstellar_raider", "star_pilot"};
        for (int i = 0; i < residents.length; i++)
            spawn(level, "immersiveastra:" + residents[i], 6.5 + i % 6 * 6, 180, 8.5 + i / 6 * 8);
        for (int i = 0; i < 3; i++) {
            String id = new String[]{"astrathief:thief", "astrathief:martian_thief", "astrathief:venusian_thief"}[i];
            if (BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(id)))
                spawn(level, id, 6.5 + i * 6, 180, 25.5);
        }
        if (BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse("bandfolk:rebel")))
            spawn(level, "bandfolk:rebel", 25, 180, 25);
        tank = spawn(level, "immersiveastra:armored_vehicle", 7, 180, 37);
        spawn(level, "immersiveastra:spring_tank", 17, 180, 37);
        fighter = spawn(level, "immersiveastra:space_fighter", 31, 180, 37);
        spawn(level, "immersiveastra:anti_air_gun", 40, 180, 27);
        spawn(level, "immersiveastra:ground_machine_gun", 40, 180, 19);
        player.teleportTo(level, 21, 182, 29, 180, 12);
    }

    private static void ocean(ServerPlayer player) {
        var level = world(player, "immersiveastra:europa");
        floor(level, new BlockPos(96, 79, 96), new BlockPos(127, 79, 115));
        for (var p : BlockPos.betweenClosed(96, 80, 96, 127, 86, 115))
            level.setBlock(p, Blocks.WATER.defaultBlockState(), 3);
        level.getEntities((Entity)null, new AABB(96, 79, 96, 128, 90, 116),
                entity -> entity.getTags().contains("planet_client_qa")).forEach(Entity::discard);
        String[] ids = {"europa_medusan", "europa_medusan_leader", "europa_giant_krill", "europa_super_jellyfish"};
        for (int i = 0; i < ids.length; i++) spawn(level, "immersiveastra:" + ids[i], 100 + i * 7, 82, 103);
        player.teleportTo(level, 111, 83, 113, 180, 0);
    }

    private static void exchange(ServerPlayer player) {
        var level = world(player, "gcyr:mars");
        floor(level, new BlockPos(1000, 173, 1000), new BlockPos(1050, 173, 1050));
        for (int x = 61; x <= 67; x++) for (int z = 61; z <= 67; z++) level.getChunk(x, z);
        var source = player.server.createCommandSourceStack().withLevel(level).withPermission(4).withSuppressedOutput();
        player.server.getCommands().performPrefixedCommand(source,
                "place template immersiveastra:interstellar_exchange 1008 174 1008");
        core = find(level, "immersiveastra:exchange_core");
        if (core == null) throw new IllegalStateException("Exchange template has no core");
        player.teleportTo(level, core.getX() + .5, core.getY() + 1, core.getZ() - 20.5, 0, 0);
    }

    private static BlockPos find(ServerLevel level, String id) {
        var block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow();
        for (var pos : BlockPos.betweenClosed(1008, 174, 1008, 1041, 199, 1041))
            if (level.getBlockState(pos).is(block)) return pos.immutable();
        return null;
    }

    private static void terminal(ServerPlayer player, boolean vault) {
        if (core == null) exchange(player);
        var level = world(player, "gcyr:mars");
        var pos = find(level, vault ? "immersiveastra:exchange_vault" : "immersiveastra:exchange_key_chest");
        if (pos == null) throw new IllegalStateException("Missing exchange terminal");
        if (vault) player.getPersistentData().putLong("AstraLiftAccess", core.asLong());
        else player.getPersistentData().remove("AstraLiftAccess");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.teleportTo(level, pos.getX() + .5, pos.getY(), pos.getZ() + 2.5, 180, 24);
    }
}
