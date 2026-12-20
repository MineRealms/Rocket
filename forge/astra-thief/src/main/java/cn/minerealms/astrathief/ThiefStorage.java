package cn.minerealms.astrathief;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.BlockSnapshot;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.fml.event.lifecycle.InterModProcessEvent;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToIntBiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.world.entity.LivingEntity;

public final class ThiefStorage {
    private static final String GENERATED = AstraThief.ID + ":generated_loot";
    private static final String BAIT_GRACE_UNTIL = AstraThief.ID + ":placement_grace_until";
    private static final int BAIT_GRACE_TICKS = 12 * 20;
    private static final TagKey<Block> PROTECTED = TagKey.create(Registries.BLOCK, AstraThief.id("protected_storage"));
    private static final TagKey<Block> EXTRA_STORAGE = TagKey.create(Registries.BLOCK, AstraThief.id("stealable_storage"));
    private static BiPredicate<ServerLevel, BlockPos> bandfolkProtectedLand = (level, pos) -> false;
    private static ToIntBiFunction<ServerLevel, BlockPos> bandfolkStorage = (level, pos) -> 0;
    private static Predicate<LivingEntity> alienResidents = entity -> false;

    @SuppressWarnings("unchecked")
    static void connectBandfolk(InterModProcessEvent event) {
        event.getIMCStream("storage_access"::equals)
                .filter(message -> "bandfolk".equals(message.senderModId()))
                .map(message -> message.messageSupplier().get())
                .filter(ToIntBiFunction.class::isInstance).findFirst()
                .ifPresent(access -> bandfolkStorage = (ToIntBiFunction<ServerLevel, BlockPos>) access);
        event.getIMCStream("protected_land"::equals)
                .filter(message -> "bandfolk".equals(message.senderModId()))
                .map(message -> message.messageSupplier().get())
                .filter(BiPredicate.class::isInstance).findFirst()
                .ifPresent(access -> bandfolkProtectedLand = (BiPredicate<ServerLevel, BlockPos>) access);
        event.getIMCStream("exchange_protection"::equals)
                .filter(message -> "immersiveastra".equals(message.senderModId()))
                .map(message -> message.messageSupplier().get())
                .filter(BiPredicate.class::isInstance).findFirst()
                .ifPresent(access -> ThiefExchange.connect((BiPredicate<ServerLevel, BlockPos>) access));
        event.getIMCStream("civilian_detection"::equals)
                .filter(message -> "immersiveastra".equals(message.senderModId()))
                .map(message -> message.messageSupplier().get())
                .filter(Predicate.class::isInstance).findFirst()
                .ifPresent(access -> alienResidents = (Predicate<LivingEntity>) access);
    }

    static boolean alienResident(LivingEntity entity) { return alienResidents.test(entity); }

    static boolean protectedLand(ServerLevel level, BlockPos pos) {
        return ThiefExchange.protects(level, pos) || bandfolkProtectedLand.test(level, pos);
    }

    static void playerPlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var placed : multi.getReplacedBlockSnapshots()) markNewStorage(level, placed);
        } else markNewStorage(level, event.getBlockSnapshot());
    }

    private static void markNewStorage(ServerLevel level, BlockSnapshot placed) {
        var pos = placed.getPos();
        if (placed.getReplacedBlock().is(level.getBlockState(pos).getBlock())) return;
        var box = level.getBlockEntity(pos);
        if (box != null && supported(box)) {
            box.getPersistentData().putLong(BAIT_GRACE_UNTIL, level.getGameTime() + BAIT_GRACE_TICKS);
            box.setChanged();
        }
    }

    public static void rememberGeneratedLoot(RandomizableContainerBlockEntity container) {
        if (!supported(container) || !(container.getLevel() instanceof ServerLevel)
                || container.getPersistentData().getBoolean(GENERATED)) return;
        container.getPersistentData().putBoolean(GENERATED, true);
        container.setChanged();
    }

    static boolean protectedBlock(BlockState state) {
        var name = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return state.is(PROTECTED) || name != null && ThiefConfig.PROTECTED_CONTAINERS.get().contains(name.toString());
    }

    interface Storage {
        int slots();
        ItemStack extract(int slot, int amount, boolean simulate);
        void setChanged();
    }

    private record VanillaStorage(Container inventory) implements Storage {
        @Override public int slots() { return inventory.getContainerSize(); }

        @Override public ItemStack extract(int slot, int amount, boolean simulate) {
            if (!simulate) return inventory.removeItem(slot, amount);
            var stack = inventory.getItem(slot);
            return stack.copyWithCount(Math.min(amount, stack.getCount()));
        }

        @Override public void setChanged() { inventory.setChanged(); }
    }

    private record ForgeStorage(BlockEntity box, IItemHandler inventory) implements Storage {
        @Override public int slots() { return inventory.getSlots(); }

        @Override public ItemStack extract(int slot, int amount, boolean simulate) {
            return inventory.extractItem(slot, amount, simulate);
        }

        @Override public void setChanged() { box.setChanged(); }
    }

    @Nullable static Storage available(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        var box = level.getBlockEntity(pos);
        if (box == null || !supported(box) || protectedStorage(level, pos, box)) return null;
        var state = box.getBlockState();
        if (box instanceof ChestBlockEntity chest && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            var other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!level.hasChunkAt(other) || !(level.getBlockEntity(other) instanceof ChestBlockEntity half)) return null;
            if (protectedStorage(level, other, half)) return null;
            var inventory = state.getValue(ChestBlock.TYPE) == ChestType.LEFT
                    ? new CompoundContainer(chest, half) : new CompoundContainer(half, chest);
            return new VanillaStorage(inventory);
        }
        if (vanillaBox(box)) return new VanillaStorage((Container) box);
        var handler = box.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
        if (handler != null) return new ForgeStorage(box, handler);
        return box instanceof Container inventory ? new VanillaStorage(inventory) : null;
    }

    private static boolean protectedStorage(ServerLevel level, BlockPos pos, BlockEntity box) {
        return ThiefExchange.protects(level, pos) || recentlyPlaced(level, box) || box.getPersistentData().getBoolean(GENERATED)
                || box instanceof RandomizableContainerBlockEntity loot && LootEvidence.hasPendingLoot(loot)
                || box instanceof BaseContainerBlockEntity locked && LootEvidence.locked(locked)
                || protectedBlock(box.getBlockState()) || bandfolkStorage.applyAsInt(level, pos) < 0;
    }

    private static boolean recentlyPlaced(ServerLevel level, BlockEntity box) {
        return box.getPersistentData().getLong(BAIT_GRACE_UNTIL) > level.getGameTime();
    }

    private static boolean vanillaBox(BlockEntity box) {
        return box instanceof ChestBlockEntity || box instanceof BarrelBlockEntity || box instanceof ShulkerBoxBlockEntity;
    }

    private static boolean supported(BlockEntity box) {
        if (box instanceof EnderChestBlockEntity) return false;
        var state = box.getBlockState();
        return vanillaBox(box) || state.is(Tags.Blocks.CHESTS) || state.is(Tags.Blocks.BARRELS) || state.is(EXTRA_STORAGE);
    }

    static List<BlockPos> nearby(ServerLevel level, ThiefEntity thief, int radius) {
        BlockPos origin = thief.blockPosition();
        Vec3 center = origin.getCenter();
        List<BlockPos> positions = new ArrayList<>();
        for (int x = SectionPos.blockToSectionCoord(origin.getX() - radius);
                x <= SectionPos.blockToSectionCoord(origin.getX() + radius); x++) {
            for (int z = SectionPos.blockToSectionCoord(origin.getZ() - radius);
                    z <= SectionPos.blockToSectionCoord(origin.getZ() + radius); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if (inRange(pos, center, radius) && supported(entity) && !recentlyPlaced(level, entity)
                            && !ThiefExchange.protects(level, pos))
                        positions.add(pos);
                });
            }
        }
        positions.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(center)));
        return positions;
    }

    static boolean inRange(BlockPos pos, Vec3 center, int radius) {
        return Math.abs(pos.getX() + .5 - center.x) <= radius
                && Math.abs(pos.getY() + .5 - center.y) <= radius
                && Math.abs(pos.getZ() + .5 - center.z) <= radius;
    }

    @Nullable static BlockPos lidObstruction(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ShulkerBoxBlock) {
            var front = pos.relative(state.getValue(ShulkerBoxBlock.FACING));
            return level.hasChunkAt(front) && level.getBlockState(front).isRedstoneConductor(level, front) ? front : null;
        }
        var half = blockedHalf(level, pos);
        return half == null ? null : half.above();
    }

    @Nullable static BlockPos blockedHalf(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock)) return null;
        if (blockedAbove(level, pos)) return pos;
        if (state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
        var other = pos.relative(ChestBlock.getConnectedDirection(state));
        return level.hasChunkAt(other) && blockedAbove(level, other) ? other : null;
    }

    private static boolean blockedAbove(ServerLevel level, BlockPos pos) {
        var above = pos.above();
        return level.getBlockState(above).isRedstoneConductor(level, above);
    }

    static boolean visible(ThiefEntity thief, ServerLevel level, BlockPos pos) {
        return visibleFrom(thief, level, thief.getEyePosition(), pos);
    }

    static boolean visibleForTheft(ThiefEntity thief, ServerLevel level, Vec3 feet, BlockPos pos) {
        return visibleFrom(thief, level, feet.add(0, thief.getEyeHeight(), 0), pos)
                || visibleFrom(thief, level, lowerEyePosition(feet), pos);
    }

    static Vec3 lowerEyePosition(Vec3 feet) {
        return feet.add(0, .8, 0);
    }

    static boolean visibleFrom(ThiefEntity thief, ServerLevel level, Vec3 eyes, BlockPos pos) {
        return obstruction(thief, level, eyes, pos) == null;
    }

    @Nullable static BlockPos obstruction(ThiefEntity thief, ServerLevel level, Vec3 eyes, BlockPos pos) {
        var hit = level.clip(new ClipContext(eyes, Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, thief));
        return hit.getType() == HitResult.Type.BLOCK && !hit.getBlockPos().equals(pos) ? hit.getBlockPos() : null;
    }

    private ThiefStorage() {}
}
