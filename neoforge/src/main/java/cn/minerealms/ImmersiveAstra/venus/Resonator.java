package cn.minerealms.ImmersiveAstra.venus;

import static cn.minerealms.ImmersiveAstra.venus.DeepVenus.*;
import static cn.minerealms.ImmersiveAstra.venus.DeepVenus.Kind.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

final class Resonator extends Block {
    static final BooleanProperty ACTIVE = BlockStateProperties.LIT;
    static final BooleanProperty CLEARED = BooleanProperty.create("cleared");
    private static final Direction[] SIDES = {Direction.WEST, Direction.NORTH, Direction.EAST};

    Resonator() {
        super(Properties.ofFullCopy(Blocks.DEEPSLATE_BRICKS).strength(-1, 3600000).noLootTable()
                .pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(ACTIVE) ? 15 : 6));
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false).setValue(CLEARED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE, CLEARED);
    }

    private static boolean peaceful(Level level) {
        return level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
    }

    @Override public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(ACTIVE)) return;
        if (level.getNearestPlayer(pos.getX()+.5, pos.getY(), pos.getZ()+.5, 16, false) == null) {
            level.scheduleTick(pos, this, 80);
            return;
        }
        if (this == SURVEY.get()) {
            spawn(level, pos, LIGHT_GATHERER, -2, -1);
            spawn(level, pos, WELL_PATROL, 2, 1);
            if (!peaceful(level)) spawn(level, pos, MIRROR_MOTH, 0, -3);
        } else if (this == CHOIR.get() && !peaceful(level)) {
            spawn(level, pos, SILENT_PRIEST, -2, -2);
            spawn(level, pos, ECHO_GUARD, 2, -2);
            spawn(level, pos, RIFT_BORER, 0, 3);
        } else if (this == ALTAR.get() && !peaceful(level)) {
            spawn(level, pos, WELL_LISTENER, 2, -2);
        }
        level.setBlockAndUpdate(pos, state.setValue(ACTIVE, true));
        chime(level, pos);
    }

    static boolean spawn(ServerLevel level, BlockPos pos, Kind kind, int x, int z) {
        var actor = kind.type.get().create(level);
        if (actor == null) return false;
        actor.station(pos);
        actor.moveTo(pos.getX()+x+.5, pos.getY() + (kind == BLIND_PRELATE ? 1 : 0), pos.getZ()+z+.5, 0, 0);
        return level.noCollision(actor) && level.addFreshEntity(actor);
    }

    private static void chime(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, .85f);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX()+.5, pos.getY()+1.1, pos.getZ()+.5, 12, .35,.45,.35,.02);
    }

    private static boolean present(ServerLevel level, BlockPos center, Kind kind) {
        return !level.getEntities(kind.type.get(), new AABB(center).inflate(16),
                a -> a.isAlive() && a.stationedAt(center)).isEmpty();
    }

    static int activeCount(ServerLevel level, BlockPos center) {
        int count = 0;
        for (var side : SIDES) {
            var pos = center.relative(side, 3);
            if (!level.hasChunkAt(pos)) return 3;
            var state = level.getBlockState(pos);
            if (state.getBlock() instanceof Resonator && state.getValue(ACTIVE)) count++;
        }
        return count;
    }

    static void trace(ServerLevel level, BlockPos center, Vec3 eye) {
        for (var side : SIDES) {
            var node = center.relative(side, 3);
            if (!level.hasChunkAt(node)) continue;
            var state = level.getBlockState(node);
            if (!(state.getBlock() instanceof Resonator) || !state.getValue(ACTIVE)) continue;
            var color = side == Direction.WEST ? Resonance.LENS : side == Direction.NORTH ? Resonance.BELL : Resonance.SEAL;
            var start = Vec3.atCenterOf(node).add(0, .55, 0);
            for (int i=0; i<10; i++) {
                Vec3 p = start.lerp(eye, i/10.0);
                level.sendParticles(color.dust, p.x, p.y, p.z, 1, .025, .025, .025, 0);
            }
        }
    }

    static Resonance nextSpell(ServerLevel level, BlockPos center, int index) {
        if (center == null) return Resonance.BELL;
        for (int i=0; i<3; i++) {
            int n = Math.floorMod(index+i, 3);
            var node = level.getBlockState(center.relative(SIDES[n], 3));
            if (node.getBlock() instanceof Resonator && node.getValue(ACTIVE))
                return switch (n) {
                    case 0 -> Resonance.LENS;
                    case 1 -> Resonance.BELL;
                    default -> Resonance.SEAL;
                };
        }
        return Resonance.LENS;
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isSpectator()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server) {
            String message = operate(server, pos, state, player, hand);
            player.displayClientMessage(Component.translatable("well.immersiveastra."+message), true);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private String operate(ServerLevel level, BlockPos pos, BlockState state, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (this == SURVEY.get() || this == CHOIR.get() || this == ALTAR.get()) {
            if (!state.getValue(ACTIVE)) {
                tick(state, level, pos, level.random);
                return "wake";
            }
            if (ModList.get().isLoaded("thaumcraft") && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("thaumcraft:thaumometer"))
                    && held.is(BuiltInRegistries.ITEM.get(ResourceLocation.parse("thaumcraft:thaumometer")))) {
                flags(player).putBoolean("AstraWellScan", true);
                chime(level, pos);
                return "scan";
            }
        }
        if (this == SURVEY.get()) {
            if (present(level, pos, MIRROR_MOTH)) return "moth";
            if (!state.getValue(CLEARED)) {
                level.setBlockAndUpdate(pos, state.setValue(CLEARED, true));
                give(player, PASS.get());
                return "pass";
            }
            return "survey";
        }
        if (this == CHOIR.get()) {
            VenusActor.attractListeners(level, pos);
            chime(level,pos);
            if (held.is(CLAPPER.get()) && exchange(player, hand, CLAPPER.get(), VenusUnderground.PLATE.get(), Resonance.BELL.item.get()))
                return "repaired";
            if (held.is(VenusUnderground.PLATE.get()) && !state.getValue(CLEARED)) {
                level.setBlockAndUpdate(pos, state.setValue(CLEARED, true));
                give(player, CLAPPER.get());
                return "tuned";
            }
            return "choir";
        }
        if (this == ALTAR.get()) {
            if (held.is(SHARD.get()) && flags(player).getBoolean("AstraWellResearch")
                    && exchange(player, hand, SHARD.get(), VenusContent.EXCHANGE_VOUCHER.get(), Resonance.SEAL.item.get()))
                return "repaired";
            if (present(level, pos, BLIND_PRELATE)) return "shield";
            boolean scanned = flags(player).getBoolean("AstraWellScan") && ModList.get().isLoaded("thaumcraft");
            if (!held.is(VenusUnderground.CALIBRATOR.get()) && !held.is(PASS.get())
                    && !(scanned && held.is(VenusUnderground.LENS.get()))) return "altar";
            if (peaceful(level)) {
                if (!state.getValue(CLEARED)) victory(level, pos, player);
                else flags(player).putBoolean("AstraWellResearch", true);
                return "quiet";
            }
            for (var side : SIDES) {
                var node = pos.relative(side, 3);
                if (!(level.getBlockState(node).getBlock() instanceof Resonator)) return "broken";
            }
            if (!spawn(level, pos, BLIND_PRELATE, 0, 0)) return "blocked";
            for (var side : SIDES) {
                var node = pos.relative(side, 3);
                level.setBlockAndUpdate(node, level.getBlockState(node).setValue(ACTIVE, true));
            }
            return "shield";
        }
        Direction side = this == AMBER.get() ? Direction.WEST : this == SLATE.get() ? Direction.NORTH : Direction.EAST;
        var center = pos.relative(side.getOpposite(), 3);
        chime(level, pos);
        VenusActor.attractListeners(level, pos);
        if (!state.getValue(ACTIVE) || !present(level, center, BLIND_PRELATE)) return "sleep";
        if (activeCount(level, center) <= 1) return "open";
        level.setBlockAndUpdate(pos, state.setValue(ACTIVE, false));
        return activeCount(level, center) == 1 ? "open" : "one_more";
    }

    static CompoundTag flags(Player player) {
        var data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    static void victory(ServerLevel level, BlockPos pos, Player player) {
        var state = level.getBlockState(pos);
        if (!state.is(ALTAR.get())) return;
        if (!state.getValue(CLEARED)) {
            give(player, SHARD.get());
            level.setBlockAndUpdate(pos, state.setValue(CLEARED, true));
        }
        for (var side : SIDES) {
            var node = pos.relative(side, 3);
            if (level.getBlockState(node).getBlock() instanceof Resonator)
                level.setBlockAndUpdate(node, level.getBlockState(node).setValue(ACTIVE, false));
        }
        for (Player nearby : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(10), p -> !p.isSpectator())) {
            flags(nearby).putBoolean("AstraWellResearch", true);
            nearby.displayClientMessage(Component.translatable("well.immersiveastra.victory"), true);
        }
        flags(player).putBoolean("AstraWellResearch", true);
        chime(level, pos);
    }

    private static void give(Player player, Item item) {
        ItemStack stack = new ItemStack(item);
        if (!player.addItem(stack)) player.drop(stack, false);
    }

    private static boolean exchange(Player player, InteractionHand hand, Item payment, Item extra, Item result) {
        var held = player.getItemInHand(hand);
        if (!held.is(payment)) return false;
        int slot = player.getInventory().findSlotMatchingItem(new ItemStack(extra));
        if (slot < 0) return false;
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
            player.getInventory().getItem(slot).shrink(1);
        }
        give(player, result);
        return true;
    }

    static void trade(ServerLevel level, Player player, InteractionHand hand, Kind role, BlockPos home) {
        boolean gatherer = role == LIGHT_GATHERER;
        String key = gatherer ? "gatherer" : "patrol";
        if (home != null && present(level, home, MIRROR_MOTH)) key = "moth";
        else if (TempleAltar.redeem(player, hand, gatherer)) return;
        else if (flags(player).getBoolean("AstraWellResearch") && exchange(player, hand, SHARD.get(),
                VenusContent.EXCHANGE_VOUCHER.get(), Resonance.SEAL.item.get())) key = "repaired";
        else if (exchange(player, hand, gatherer ? VenusUnderground.LENS.get() : VenusUnderground.CALIBRATOR.get(),
                VenusContent.EXCHANGE_VOUCHER.get(), role.focus.item.get())) key = "repaired";
        player.displayClientMessage(Component.translatable("well.immersiveastra."+key), true);
    }
}
