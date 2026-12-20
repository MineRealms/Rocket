package cn.minerealms.armory;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;

class WorkshopBlock extends Block {
    static final IntegerProperty POWER = BlockStateProperties.POWER;
    final Gear gear;

    WorkshopBlock(Gear gear) {
        super(BlockBehaviour.Properties.of().strength(2).lightLevel(s -> s.getValue(POWER) > 0 ? 9 : 0));
        this.gear = gear;
        registerDefaultState(defaultBlockState().setValue(POWER, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWER);
    }

    @Override public net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.world.phys.shapes.CollisionContext context) {
        if (gear == Gear.LASER_CANNON || gear == Gear.LUV_LASER_CANNON) return Block.box(1, 0, 1, 15, 15, 15);
        if (gear == Gear.AURORA_PAD) return Block.box(0, 0, 0, 16, 16, 16);
        if (gear == Gear.SHATTER_CROWN) return Block.box(2, 0, 2, 14, 15, 14);
        if (gear == Gear.ARCHIVE_DESK) return Block.box(0, 0, 0, 16, 15, 16);
        return super.getShape(state, level, pos, context);
    }

    void start(ServerPlayer p, BlockPos pos) {
        ServerLevel level = p.serverLevel();
        var state = level.getBlockState(pos);
        if (!p.mayBuild() || !level.mayInteract(p, pos) || state.getValue(POWER) != 0) return;
        boolean calibrated = Armory.calibrated(p.getOffhandItem());
        level.setBlock(pos, state.setValue(POWER, calibrated ? 15 : 8), 3);
        level.scheduleTick(pos, this, 1);
        p.displayClientMessage(Component.translatable("mrarmory.watch", calibrated ? 15 : 8), true);
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int power = state.getValue(POWER);
        if (gear != Gear.BEACON || power == 0) return;
        Vec3 center = Vec3.atCenterOf(pos);
        for (var e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(6), t -> t instanceof Enemy)) {
            Vec3 eye = e.getEyePosition();
            if (level.clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e))
                    .getBlockPos().equals(pos)) e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 50));
        }
        level.setBlock(pos, state.setValue(POWER, power - 1), 3);
        if (power > 1) level.scheduleTick(pos, this, 20);
    }
}
