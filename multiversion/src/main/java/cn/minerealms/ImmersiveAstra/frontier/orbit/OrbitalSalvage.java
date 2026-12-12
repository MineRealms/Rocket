package cn.minerealms.ImmersiveAstra.frontier.orbit;

import static cn.minerealms.ImmersiveAstra.frontier.orbit.SalvageData.*;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import cn.minerealms.ImmersiveAstra.station.StationSystems;
import com.gregtechceu.gtceu.api.material.ChemicalHelper;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class OrbitalSalvage {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    static final DeferredHolder<EntityType<?>, EntityType<CoronaJelly>> JELLY = TYPES.register("corona_jelly", () ->
            EntityType.Builder.<CoronaJelly>of(CoronaJelly::new, MobCategory.CREATURE)
                    .sized(1.2F, 1.55F).clientTrackingRange(7).build("immersiveastra:corona_jelly"));
    private static final DeferredHolder<Item, Item> EGG = Astra.ITEMS.register("corona_jelly_spawn_egg",
            () -> new DeferredSpawnEggItem(JELLY, 0x442970, 0x85ffe6, new Item.Properties()));
    static final DeferredHolder<Item, Item> TRACKER = Astra.ITEMS.register("orbit_receiver", Tracker::new);
    static final DeferredHolder<Block, Block> HULL = panel("drift_hull", 0);
    static final DeferredHolder<Block, Block> TREAD = panel("drift_walkway", 5);
    static final DeferredHolder<Block, Block> ARRAY = panel("drift_array", 1);
    static final DeferredHolder<Block, Block> BEACON = panel("drift_beacon", 15);
    static final DeferredHolder<Block, Block> RELAY = Astra.BLOCKS.register("drift_relay", Relay::new);
    static final String HOME = "AstraDriftHome";
    static final String STATION = "AstraDriftStation";

    private OrbitalSalvage() {}

    private static DeferredHolder<Block, Block> panel(String name, int light) {
        return Astra.BLOCKS.register(name, () -> new Block(Block.Properties.of().strength(2.5F, 5F)
                .sound(SoundType.METAL).requiresCorrectToolForDrops().lightLevel(s -> light)));
    }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(OrbitalSalvage::attributes);
        for (var block : List.of(HULL, TREAD, ARRAY, BEACON, RELAY))
            Astra.ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
        NeoForge.EVENT_BUS.register(OrbitalSalvage.class);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(JELLY.get(), CoronaJelly.attributes().build());
    }

    public static void displayItems(CreativeModeTab.Output output) {
        output.accept(TRACKER.get());
        for (var block : List.of(HULL, TREAD, ARRAY, BEACON, RELAY)) output.accept(block.get());
        output.accept(EGG.get());
    }

    private record Station(UUID id, BlockPos core) {
        // Fit the wreck inside this station’s 32 m claim between the lower expansion deck and the berth.
        BlockPos anchor() { return core.offset(-8, -8, -16); }
    }

    private static Station check(ServerPlayer player) {
        if (player instanceof FakePlayer || !player.isAlive() || player.isSpectator() || player.isPassenger()
                || !player.mayBuild()) return null;
        ServerLevel level = player.serverLevel();
        BlockPos center = SpaceRuntime.inSpace(level) ? StationSystems.ownedStation(player, level) : null;
        if (center != null && center.closerToCenterThan(player.position(), 64)
                && StationSystems.orbiting(level, center, StationSystems.bodyAt(level, center))
                && StationSystems.breathable(level, center)) return new Station(player.getUUID(), center);
        message(player, "denied");
        return null;
    }

    static Component label(String key, Object... args) {
        return Component.translatable("immersiveastra.drift." + key, args);
    }

    private static void message(Player player, String key, Object... args) {
        player.displayClientMessage(label(key, args), true);
    }

    private static final class Tracker extends Item {
        Tracker() { super(new Properties().stacksTo(1)); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(label("guide"));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var held = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(held);
            if (player instanceof ServerPlayer serverPlayer) trace(serverPlayer);
            return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
        }
    }

    private static void trace(ServerPlayer player) {
        var station = check(player);
        if (station == null) return;
        ServerLevel level = player.serverLevel();
        var data = SalvageData.get(level);
        var signal = data.find(station.id);
        if (signal == null) {
            if (!player.isShiftKeyDown() || !station.core().closerToCenterThan(player.position(), 8)) {
                message(player, "guide");
                return;
            }
            player.getCooldowns().addCooldown(TRACKER.get(), 40);
            if (!DerelictStation.dock(level, player, station.anchor(), station.id, data)) {
                message(player, "blocked");
                return;
            }
            player.sendSystemMessage(label("found", station.anchor().offset(DerelictStation.PAD).toShortString()));
            signal = data.find(station.id);
        }
        message(player, signal.hint());
        if (!signal.has(CLAIMED)) {
            BlockPos pos = station.anchor().offset(!signal.has(WEST) ? DerelictStation.PORT :
                    !signal.has(EAST) ? DerelictStation.STARBOARD : DerelictStation.PAD);
            level.sendParticles(player, ParticleTypes.END_ROD, true,
                    pos.getX()+.5, pos.getY()+1.5, pos.getZ()+.5, 28, .2, .7, .2, .025);
        }
    }

    private static final class Relay extends Block {
        Relay() {
            super(Properties.of().strength(2.5f, 6f).sound(SoundType.METAL).requiresCorrectToolForDrops()
                    .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 14 : 6));
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.LIT);
        }

        @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer actor) {
                var station = check(actor);
                if (station != null && pos.closerToCenterThan(actor.position(), 6))
                    repair(actor.serverLevel(), actor, pos, station.anchor(), station.id, SalvageData.get(actor.serverLevel()));
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    static void repair(ServerLevel level, Player player, BlockPos pos, BlockPos anchor, UUID station, SalvageData data) {
        var signal = data.find(station);
        var offset = pos.subtract(anchor);
        int side = offset.equals(DerelictStation.PORT) ? WEST : offset.equals(DerelictStation.STARBOARD) ? EAST : 0;
        if (signal == null || side == 0 || !level.getBlockState(pos).is(RELAY.get())) return;
        ItemStack held = player.getMainHandItem();
        if (signal.has(side)) {
            if (held.is(TRACKER.get()) && signal.has(BOTH) && !signal.has(CLAIMED))
                retrieve(level, player, station, data);
            else message(player, signal.hint());
            return;
        }
        if (side == WEST ? !held.is(ChemicalHelper.getTag(TagPrefix.plate, GTMaterials.Copper))
                : !held.is(Items.REDSTONE_TORCH)) {
            message(player, side == WEST ? "west" : "east");
            return;
        }
        if (!data.advance(station, side)) return;
        if (!player.getAbilities().instabuild) held.shrink(1);
        level.setBlock(pos, level.getBlockState(pos).setValue(BlockStateProperties.LIT, true), Block.UPDATE_CLIENTS);
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, side == WEST ? .85f : 1.2f);
        message(player, data.find(station).hint());
    }

    private static void retrieve(ServerLevel level, Player player, UUID station, SalvageData data) {
        if (!data.advance(station, CLAIMED)) {
            message(player, data.find(station).hint());
            return;
        }
        if (level.getEntity(data.find(station).drone()) instanceof Mob drone) {
            drone.setCustomName(label("online"));
            drone.setGlowingTag(false);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, drone.getX(), drone.getY()+.5,
                    drone.getZ(), 24, .4, .3, .4, .025);
        }
        ItemStack lights = new ItemStack(BEACON.get(), 6);
        if (!player.addItem(lights)) player.drop(lights, false);
        level.playSound(null, player.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, .8f, 1.2f);
        message(player, "done");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void rescue(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)
                || event.getTarget().getType() != Civilization.MENDER.get() || !player.getMainHandItem().is(TRACKER.get())
                || player.distanceToSqr(event.getTarget()) > 36 || !event.getTarget().getPersistentData().hasUUID(STATION)) return;
        var station = check(player);
        if (station == null) return;
        var data = SalvageData.get(player.serverLevel());
        var signal = data.find(station.id);
        if (signal != null && signal.drone().equals(event.getTarget().getUUID())) {
            retrieve(player.serverLevel(), player, station.id, data);
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
        }
    }

    /** Only sentries deployed with a derelict carry this key. Never modify naturally placed lunar sentries. */
    @SubscribeEvent public static void patrol(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Mob bot) || bot.getType() != Civilization.SENTRY.get()
                || !(bot.level() instanceof ServerLevel level) || bot.tickCount % 10 != 0) return;
        var tag = bot.getPersistentData();
        if (!tag.hasUUID(STATION) || !tag.contains(HOME)) return;
        var signal = SalvageData.get(level).find(tag.getUUID(STATION));
        if (signal == null || signal.has(BOTH)) {
            bot.setTarget(null);
            bot.setNoAi(true);
            bot.setCustomName(label("standby"));
            tag.remove(HOME);
            return;
        }
        var origin = BlockPos.of(tag.getLong(HOME));
        if (!origin.closerToCenterThan(bot.position(), 6)) {
            bot.setTarget(null);
            if (level.hasChunkAt(origin) && level.isEmptyBlock(origin) && level.isEmptyBlock(origin.above())) {
                bot.getNavigation().stop();
                bot.teleportTo(origin.getX()+.5, origin.getY(), origin.getZ()+.5);
                bot.setDeltaMovement(Vec3.ZERO);
            }
        }
    }
}
