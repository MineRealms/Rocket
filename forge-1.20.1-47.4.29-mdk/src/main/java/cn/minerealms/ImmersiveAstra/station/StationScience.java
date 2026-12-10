package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

final class StationScience {
    private static final TagKey<Block> REGOLITH = TagKey.create(Registries.BLOCK, id("surveyable_regolith"));
    private static final ResourceLocation LIQUID_STARLIGHT = ResourceLocation.parse("astralsorcery:liquid_starlight");

    private StationScience() {}

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, path); }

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

    static final class Canister extends Item {
        Canister() { super(new Properties().stacksTo(16)); }

        @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
            if (!(context.getLevel() instanceof ServerLevel level)) {
                return context.getLevel().getBlockState(context.getClickedPos()).is(REGOLITH)
                        ? InteractionResult.SUCCESS : InteractionResult.PASS;
            }
            if (!(context.getPlayer() instanceof ServerPlayer player) || player.isSpectator() || player.isPassenger()
                    || !level.dimension().equals(StationService.moon(level.getServer()))) return InteractionResult.PASS;
            var pos = context.getClickedPos();
            var state = level.getBlockState(pos);
            boolean lander = !level.getEntitiesOfClass(LunarCraftEntity.class, new AABB(pos).inflate(32),
                    craft -> craft.phase() == LunarCraftEntity.Phase.LANDED && player.getUUID().equals(craft.owner())).isEmpty();
            if (!lander || !state.is(REGOLITH)) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.sample.site"), true);
                return InteractionResult.FAIL;
            }
            if (ForgeHooks.onBlockBreakEvent(level, player.gameMode.getGameModeForPlayer(), player, pos) < 0
                    || !level.destroyBlock(pos, false, player)) return InteractionResult.FAIL;
            exchange(player, context.getHand(), new ItemStack(StationEquipment.LUNAR_CORE.get()));
            return InteractionResult.CONSUME;
        }
    }

    static final class BerthGuide extends Item {
        BerthGuide() { super(new Properties()); }

        @Override public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
            if (!context.getLevel().getBlockState(context.getClickedPos()).is(StationMachines.CORE.getBlock())) {
                return InteractionResult.PASS;
            }
            if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
            var player = context.getPlayer();
            var pos = context.getClickedPos();
            var station = StationModules.station(level, pos);
            if (player == null || player.isSpectator() || station == null || !station.canBuild(player.getUUID())
                    || !pos.equals(station.core()) || station.status != StationData.Status.READY
                    || station.travel != StationData.Travel.IDLE || station.berthGuide) return InteractionResult.FAIL;
            station.berthGuide = true;
            station.revision++;
            if (!player.isCreative()) context.getItemInHand().shrink(1);
            StationData.get(level.getServer()).setDirty();
            player.displayClientMessage(Component.translatable("immersiveastra.station.berth.installed"), true);
            return InteractionResult.CONSUME;
        }
    }

    static final class Instrument extends Block {
        private final boolean stellar;

        Instrument(boolean stellar) {
            super(StationEquipment.metal());
            this.stellar = stellar;
        }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                                InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            var station = StationModules.station(server, pos);
            if (station == null || !station.canBuild(player.getUUID()) || station.status != StationData.Status.READY
                    || station.travel != StationData.Travel.IDLE
                    || !StationPressure.habitable(server, station, player.getEyePosition())
                    || !StationPressure.habitable(server, station, Vec3.atCenterOf(pos))) return InteractionResult.FAIL;

            if (!StationModules.upgraded(server, station, StationModule.EV_WORKSHOP, false)) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.module.ev"), true);
                return InteractionResult.FAIL;
            }
            var vacuum = StationModules.at(server, station, StationModule.VACUUM, StationServiceModule.class);
            boolean vacuumAssist = vacuum != null && vacuum.available(false);
            int energy = vacuumAssist ? 2000 : 4000;
            if (station.energy < energy) return InteractionResult.FAIL;
            var view = stellar ? StationService.view(station) : null;
            if (stellar && (!observationWindow(server, pos) || view == null || view.light().visibleFraction() < .25)) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.science.observation"), true);
                return InteractionResult.FAIL;
            }

            var input = player.getItemInHand(hand).copyWithCount(1);
            int essentia = vacuumAssist ? 4 : 8;
            var result = stellar ? stellarRemainder(input) : essentiaRemainder(server, input, essentia);
            if (result == null) {
                player.displayClientMessage(Component.translatable(stellar ? "immersiveastra.station.science.starlight" :
                        "immersiveastra.station.science.essentia", essentia), true);
                return InteractionResult.FAIL;
            }
            if (vacuumAssist && !vacuum.supply(false)) return InteractionResult.FAIL;
            station.energy -= energy;
            exchange(player, hand, result);
            var output = new ItemStack(stellar ? StationEquipment.STAR_CELL.get() : StationEquipment.ESSENTIA_FLASK.get(),
                    stellar && vacuumAssist ? 2 : 1);
            if (!stellar) output.getOrCreateTag().putUUID("Station", station.id);
            deliver(player, output);
            StationData.get(server.getServer()).setDirty();
            server.sendParticles(stellar ? ParticleTypes.END_ROD : ParticleTypes.PORTAL,
                    pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 16, .3, .4, .3, .01);
            return InteractionResult.CONSUME;
        }
    }

    private static boolean observationWindow(ServerLevel level, BlockPos pos) {
        for (var direction : Direction.Plane.HORIZONTAL) {
            for (int depth = 1; depth <= 6; depth++) {
                var next = level.getBlockState(pos.relative(direction, depth).above());
                if (next.is(StationBlocks.WINDOW.get())) return true;
                if (!next.isAir()) break;
            }
        }
        return false;
    }

    private static ItemStack stellarRemainder(ItemStack input) {
        if (!ModList.get().isLoaded("astralsorcery")) return null;
        var starlight = ForgeRegistries.FLUIDS.getValue(LIQUID_STARLIGHT);
        var handler = FluidUtil.getFluidHandler(input).orElse(null);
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
            if (!ModList.get().isLoaded("astralsorcery") || !PlanetRegistry.weightless(level)) return InteractionResultHolder.pass(stack);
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
            var tag = stack.getTag();
            if (!ModList.get().isLoaded("thaumcraft") || tag == null || !tag.hasUUID("Station")
                    || player.isPassenger() || player.isSpectator()) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer operator) {
                var station = StationService.current(operator);
                if (station == null || !station.id.equals(tag.getUUID("Station"))
                        || player.distanceToSqr(Vec3.atCenterOf(station.core())) > 32 * 32) return InteractionResultHolder.fail(stack);
                var server = operator.serverLevel();
                var exit = StationTemplate.dockTransfer(server, station, player);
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
