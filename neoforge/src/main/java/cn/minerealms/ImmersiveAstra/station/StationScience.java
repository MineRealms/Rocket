package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.fml.ModList;

public final class StationScience {
    private static final ResourceLocation LIQUID_STARLIGHT = ResourceLocation.parse("astralsorcery:liquid_starlight");
    private static final java.util.function.Supplier<Item> STAR_CELL = Astra.ITEMS.register("orbital_star_cell", StarCell::new);
    private static final java.util.function.Supplier<Item> ESSENTIA_FLASK = Astra.ITEMS.register("condensed_astral_essentia", PhaseFlask::new);

    private StationScience() {}

    public static void init(IEventBus bus) {
        register(bus, "astralsorcery", "orbital_observatory", true);
        register(bus, "thaumcraft", "orbital_essentia_lab", false);
    }

    private static void register(IEventBus bus, String mod, String id, boolean stellar) {
        var block = Astra.BLOCKS.register(id, () -> new Instrument(stellar));
        var item = Astra.ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (!ModList.get().isLoaded(mod) || event.getTabKey() != CreativeModeTabs.FUNCTIONAL_BLOCKS) return;
            event.accept(item.get());
            event.accept(stellar ? STAR_CELL.get() : ESSENTIA_FLASK.get());
        });
    }

    private static StationService station(ServerLevel level, BlockPos pos) {
        if (!SpaceRuntime.inSpace(level)) return null;
        var wing = StationWing.find(level, pos);
        return wing != null ? wing : StationIndex.get(level).local(StationSystems.cell(pos));
    }

    static void deliver(Player player, ItemStack stack) {
        if (!stack.isEmpty() && !player.addItem(stack)) player.drop(stack, false);
    }

    private static void exchange(Player player, InteractionHand hand, ItemStack remainder) {
        var held = player.getItemInHand(hand);
        if (held.getCount() == 1) player.setItemInHand(hand, remainder);
        else {
            held.shrink(1);
            deliver(player, remainder);
        }
    }

    static final class Instrument extends Block {
        private final boolean stellar;

        Instrument(boolean stellar) {
            super(Properties.of().strength(4).requiresCorrectToolForDrops());
            this.stellar = stellar;
        }

        @Override public ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || player.getItemInHand(hand).isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (!(level instanceof ServerLevel server)) return ItemInteractionResult.SUCCESS;
            if (!ModList.get().isLoaded(stellar ? "astralsorcery" : "thaumcraft")) return ItemInteractionResult.FAIL;
            var station = station(server, pos);
            if (station == null || !station.granted(player.getUUID(), StationAccess.Role.ENGINEER)
                    || !StationSystems.breathable(server, BlockPos.containing(player.getEyePosition()))
                    || !StationSystems.breathable(server, pos)) return ItemInteractionResult.FAIL;
            if (!StationWing.ready(server, station, StationModule.EV_WORKSHOP)
                    && !StationModules.Bay.UPGRADE.active(station)) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.module.ev"), true);
                return ItemInteractionResult.FAIL;
            }
            boolean vacuumAssist = StationWing.ready(server, station, StationModule.VACUUM);
            int energy = vacuumAssist ? 2000 : 4000;
            if (station.energy < energy) return ItemInteractionResult.FAIL;
            var view = stellar ? StationService.view(station) : null;
            if (stellar && (!observationWindow(server, pos) || view == null || view.light().visibleFraction() < .25)) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.science.observation"), true);
                return ItemInteractionResult.FAIL;
            }

            var input = player.getItemInHand(hand).copyWithCount(1);
            int essentia = vacuumAssist ? 4 : 8;
            var result = stellar ? stellarRemainder(input) : essentiaRemainder(server, input, essentia);
            if (result == null) {
                player.displayClientMessage(Component.translatable(stellar ? "immersiveastra.station.science.starlight" :
                        "immersiveastra.station.science.essentia", essentia), true);
                return ItemInteractionResult.FAIL;
            }
            if (!station.draw(energy)) return ItemInteractionResult.FAIL;
            exchange(player, hand, result);
            var output = new ItemStack(stellar ? STAR_CELL.get() : ESSENTIA_FLASK.get(),
                    stellar && vacuumAssist ? 2 : 1);
            if (!stellar) CustomData.update(DataComponents.CUSTOM_DATA, output, tag -> {
                tag.putUUID("StationId", station.id);
                tag.putUUID("Station", station.owner);
                tag.putLong("Dock", station.center.asLong());
            });
            deliver(player, output);
            StationIndex.get(server).setDirty();
            server.sendParticles(stellar ? ParticleTypes.END_ROD : ParticleTypes.PORTAL,
                    pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 16, .3, .4, .3, .01);
            return ItemInteractionResult.CONSUME;
        }
    }

    private static boolean observationWindow(ServerLevel level, BlockPos pos) {
        for (var direction : Direction.Plane.HORIZONTAL) {
            for (int depth = 1; depth <= 6; depth++) {
                var next = level.getBlockState(pos.relative(direction, depth).above());
                if (next.is(StationSystems.WINDOW.get())) return true;
                if (!next.isAir()) break;
            }
        }
        return false;
    }

    private static ItemStack stellarRemainder(ItemStack input) {
        if (!ModList.get().isLoaded("astralsorcery")) return null;
        var starlight = BuiltInRegistries.FLUID.getOptional(LIQUID_STARLIGHT).orElse(null);
        var handler = input.getCapability(Capabilities.FluidHandler.ITEM);
        if (starlight == null || handler == null || handler.drain(new FluidStack(starlight, 1000), FluidAction.EXECUTE).getAmount() != 1000) {
            return null;
        }
        return handler.getContainer();
    }

    private static ItemStack essentiaRemainder(ServerLevel level, ItemStack input, int requested) {
        if (!ModList.get().isLoaded("thaumcraft")) return null;
        var api = EssentiaBridge.API;
        if (api == null) return null;
        try {
            int amount = (Integer) api.extract.invoke(null, level, input, api.aspect, requested, api.execute);
            return amount == requested ? input : null;
        } catch (ReflectiveOperationException | LinkageError error) {
            return null;
        }
    }

    private record EssentiaBridge(java.lang.reflect.Method extract, Object aspect, Object execute) {
        static final EssentiaBridge API = bind();

        private static EssentiaBridge bind() {
            try {
                var aspect = Class.forName("dev.tc4port.thaumcraft.api.aspect.AspectId");
                var mode = Class.forName("dev.tc4port.thaumcraft.api.essentia.EssentiaTransferMode");
                var jars = Class.forName("dev.tc4port.thaumcraft.api.essentia.FilledJarEssentiaApi");
                return new EssentiaBridge(jars.getMethod("extract", Level.class, ItemStack.class, aspect, int.class, mode),
                        aspect.getMethod("parse", String.class).invoke(null, "thaumcraft:praecantatio"),
                        mode.getField("EXECUTE").get(null));
            } catch (ReflectiveOperationException | LinkageError error) {
                com.mojang.logging.LogUtils.getLogger().warn("Thaumcraft essentia jar API unavailable", error);
                return null;
            }
        }
    }

    static final class StarCell extends Item {
        StarCell() { super(new Properties()); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (!ModList.get().isLoaded("astralsorcery") || !SpaceRuntime.inSpace(level)) return InteractionResultHolder.pass(stack);
            if (!level.isClientSide) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 2400));
                if (!player.isCreative()) stack.shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }

    static final class PhaseFlask extends Item {
        PhaseFlask() { super(new Properties().stacksTo(16)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (!ModList.get().isLoaded("thaumcraft") || !tag.hasUUID("Station")
                    || player.isPassenger() || player.isSpectator()) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer operator) {
                var station = station(operator.serverLevel(), operator.blockPosition());
                if (station == null || !(tag.hasUUID("StationId") ? station.id.equals(tag.getUUID("StationId")) : station.owner.equals(tag.getUUID("Station"))) || !station.visit(player.getUUID())
                        || station.center.asLong() != tag.getLong("Dock")
                        || player.distanceToSqr(Vec3.atCenterOf(station.center)) > 32 * 32) return InteractionResultHolder.fail(stack);
                var server = operator.serverLevel();
                var exit = StationSystems.safe(operator, server, station.center);
                if (exit == null) return InteractionResultHolder.fail(stack);
                server.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY(), player.getZ(), 32, .4, .5, .4, .2);
                operator.teleportTo(exit.x, exit.y, exit.z);
                player.setDeltaMovement(Vec3.ZERO);
                player.hurtMarked = true;
                player.fallDistance = 0;
                if (!player.isCreative()) stack.shrink(1);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }
}
