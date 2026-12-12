package cn.minerealms.ImmersiveAstra.fauna;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class VenusFireBatVent extends BaseEntityBlock {
    @Override public com.mojang.serialization.MapCodec<VenusFireBatVent> codec() {
        return com.mojang.serialization.MapCodec.unit(this);
    }

    private static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredHolder<Block, Block> VENT = BLOCKS.register("venus_thermal_vent", VenusFireBatVent::new);
    private static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Vent>> VENT_ENTITY = BLOCK_ENTITIES.register("venus_thermal_vent",
            () -> BlockEntityType.Builder.of(Vent::new, VENT.get()).build(null));
    private static final BooleanProperty RELEASED = BooleanProperty.create("released");
    private static final ResourceLocation FIRE_BAT = ResourceLocation.fromNamespaceAndPath("thaumcraft", "fire_bat");
    private static final String VENT_FIRE_BAT = "AstraVenusVentFireBat";
    static final ResourceKey<Level> VENUS = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("gcyr", "venus"));

    private VenusFireBatVent() {
        super(Properties.ofFullCopy(Blocks.POLISHED_BLACKSTONE).lightLevel(state -> state.getValue(RELEASED) ? 6 : 10));
        registerDefaultState(stateDefinition.any().setValue(RELEASED, false));
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        BLOCK_ENTITIES.register(bus);
        NeoForge.EVENT_BUS.addListener(VenusFireBatVent::keepInChamber);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RELEASED);
    }

    @Override public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Vent(pos, state);
    }

    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(RELEASED) || !level.dimension().equals(VENUS)
                || !BuiltInRegistries.ENTITY_TYPE.containsKey(FIRE_BAT)) return null;
        return createTickerHelper(type, VENT_ENTITY.get(), VenusFireBatVent::tickVent);
    }

    private static void tickVent(Level level, BlockPos pos, BlockState state, Vent vent) {
        if (state.getValue(RELEASED) || (level.getGameTime() + pos.asLong()) % 40 != 0
                || level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return;

        ServerLevel server = (ServerLevel) level;
        AABB chamber = new AABB(pos).inflate(4, 0, 4).expandTowards(0, 3, 0);
        if (server.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 6,
                entity -> !entity.isSpectator() && chamber.contains(entity.position())) == null) return;

        releaseBat(server, pos, state);
    }

    static boolean releaseBat(ServerLevel server, BlockPos pos, BlockState state) {
        if (!state.is(VENT.get()) || state.getValue(RELEASED)
                || !server.getBlockState(pos).equals(state)
                || !server.dimension().equals(VENUS) || server.getDifficulty() == Difficulty.PEACEFUL
                || !server.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return false;
        BlockPos origin = pos.above();
        if (!server.isEmptyBlock(origin) || !server.isEmptyBlock(origin.above())) return false;

        var type = BuiltInRegistries.ENTITY_TYPE.get(FIRE_BAT);
        if (type == null || !(type.create(server) instanceof Bat bat)) return false;
        bat.moveTo(origin.getX() + 0.5, origin.getY() + 0.4, origin.getZ() + 0.5, 0, 0);
        bat.finalizeSpawn(server, server.getCurrentDifficultyAt(origin), MobSpawnType.STRUCTURE, null);
        bat.setResting(false);
        bat.setPersistenceRequired();
        bat.restrictTo(origin, 5);
        bat.getPersistentData().putLong(VENT_FIRE_BAT, origin.asLong());
        if (!server.addFreshEntity(bat)) return false;

        server.setBlock(pos, state.setValue(RELEASED, true), Block.UPDATE_CLIENTS);
        return true;
    }

    public static boolean toleratesVenus(LivingEntity entity, ServerLevel level) {
        return level.dimension().equals(VENUS)
                && entity instanceof Bat
                && entity.getPersistentData().contains(VENT_FIRE_BAT, Tag.TAG_LONG)
                && entity.getType().equals(BuiltInRegistries.ENTITY_TYPE.get(FIRE_BAT));
    }

    private static void keepInChamber(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Bat bat)
                || !(bat.level() instanceof ServerLevel server) || !toleratesVenus(bat, server)) return;
        if (bat.getRemainingFireTicks() > 0) bat.clearFire();
        if (bat.tickCount % 8 != 0) return;
        BlockPos origin = BlockPos.of(bat.getPersistentData().getLong(VENT_FIRE_BAT));
        if (!origin.closerToCenterThan(bat.position(), 6) && server.hasChunkAt(origin)
                && server.getBlockState(origin.below()).is(VENT.get()) && server.isEmptyBlock(origin)) {
            bat.teleportTo(origin.getX() + 0.5, origin.getY() + 0.4, origin.getZ() + 0.5);
            bat.setDeltaMovement(0, 0, 0);
        }
    }

    private static final class Vent extends BlockEntity {
        Vent(BlockPos pos, BlockState state) {
            super(VENT_ENTITY.get(), pos, state);
        }
    }
}
