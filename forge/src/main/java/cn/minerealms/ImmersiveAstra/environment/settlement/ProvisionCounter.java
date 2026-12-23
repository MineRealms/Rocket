package cn.minerealms.ImmersiveAstra.environment.settlement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** Real, loaded residents prepare provisions from stock delivered to this counter. */
public final class ProvisionCounter extends BaseEntityBlock {
    static final int RATION_SLOT = 2;
    private static final int CROP_SLOT = 0, FUEL_SLOT = 1;
    private static final int REACH = 32;
    private static final TagKey<Item> PROVISION_CROPS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("immersiveastra", "provision_crops"));

    ProvisionCounter(Properties properties) { super(properties); }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Tile(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, HabitatCivic.COUNTER_TILE.get(), Tile::tick);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity actor, ItemStack stack) {
        if (!level.isClientSide && actor instanceof ServerPlayer owner && level.getBlockEntity(pos) instanceof Tile tile) {
            tile.owner = owner.getUUID();
            tile.setChanged();
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        var held = player.getItemInHand(hand);
        if (!held.isEmpty() && !isCrop(held) && !isFuel(held)) return InteractionResult.PASS;
        if (level instanceof ServerLevel server && player instanceof ServerPlayer actor
                && level.getBlockEntity(pos) instanceof Tile tile) {
            if (!HabitatCivic.livable(server, pos.above())) {
                actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.unsafe_counter"), true);
            } else if (!held.isEmpty()) {
                int slot = isCrop(held) ? CROP_SLOT : FUEL_SLOT;
                int inserted = held.getCount() - tile.inventory.insertItem(slot, held.copy(), false).getCount();
                if (!actor.getAbilities().instabuild) held.shrink(inserted);
                actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.counter_stocked", inserted), true);
            } else if (actor.isShiftKeyDown() || tile.inventory.getStackInSlot(RATION_SLOT).isEmpty()) {
                actor.displayClientMessage(tile.status(server), true);
            } else {
                var ration = tile.inventory.extractItem(RATION_SLOT, 1, false);
                if (!ration.isEmpty() && !actor.addItem(ration)) actor.drop(ration, false);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState after, boolean moving) {
        if (!state.is(after.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof Tile tile) {
            for (int slot = 0; slot < tile.inventory.getSlots(); slot++) {
                var stack = tile.inventory.getStackInSlot(slot);
                if (!stack.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack.copy());
            }
        }
        super.onRemove(state, level, pos, after, moving);
    }

    @Override public boolean hasAnalogOutputSignal(BlockState state) { return true; }

    @Override public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof Tile tile)) return 0;
        int count = tile.inventory.getStackInSlot(RATION_SLOT).getCount();
        return count == 0 ? 0 : 1 + count * 14 / 64;
    }

    private static boolean isCrop(ItemStack stack) {
        if (!stack.is(PROVISION_CROPS)) return false;
        var food = stack.getFoodProperties(null);
        return food == null || food.getEffects().stream().noneMatch(effect -> effect.getFirst() != null
                && effect.getFirst().getEffect().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL);
    }

    private static boolean isFuel(ItemStack stack) { return stack.is(Items.CHARCOAL) || stack.is(Items.COAL); }

    public static final class Tile extends BlockEntity {
        private static final int MEALS_PER_FUEL = 8;
        private UUID counterId = UUID.randomUUID();
        private UUID owner;
        private UUID worker;
        private int servingsOfHeat;
        private final ItemStackHandler inventory = new ItemStackHandler(3) {
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return switch (slot) {
                    case CROP_SLOT -> isCrop(stack);
                    case FUEL_SLOT -> isFuel(stack);
                    case RATION_SLOT -> stack.is(HabitatCivic.RATION.get());
                    default -> false;
                };
            }

            @Override protected void onContentsChanged(int slot) {
                setChanged();
                if (level instanceof ServerLevel server && slot == RATION_SLOT) {
                    server.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
                }
            }
        };
        private final IItemHandler automation = new IItemHandler() {
            @Override public int getSlots() { return inventory.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) { return inventory.getStackInSlot(slot); }
            @Override public int getSlotLimit(int slot) { return inventory.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return slot != RATION_SLOT && inventory.isItemValid(slot, stack);
            }
            @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return isItemValid(slot, stack) ? inventory.insertItem(slot, stack, simulate) : stack;
            }
            @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return slot == RATION_SLOT ? inventory.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
            }
        };
        private LazyOptional<IItemHandler> itemCap = LazyOptional.of(() -> automation);

        Tile(BlockPos pos, BlockState state) { super(HabitatCivic.COUNTER_TILE.get(), pos, state); }

        UUID identity() { return counterId; }
        boolean mayAssign(ServerPlayer actor) { return actor.getUUID().equals(owner); }

        boolean assign(ServerLevel server, ServerPlayer actor, Villager resident) {
            if (!mayAssign(actor) || !CivicCharter.eligible(resident, owner)
                    || resident.blockPosition().distSqr(worldPosition) > REACH * REACH
                    || !HabitatCivic.livable(server, worldPosition.above())
                    || !HabitatCivic.livable(server, resident.blockPosition().above())) return false;
            // The same resident can staff only one counter, even if the other block is unloaded.
            var data = resident.getPersistentData();
            if (worker != null && server.getEntity(worker) instanceof Villager previous
                    && previous.getPersistentData().hasUUID(CivicCharter.ASSIGNMENT)
                    && counterId.equals(previous.getPersistentData().getUUID(CivicCharter.ASSIGNMENT))) {
                previous.getPersistentData().remove(CivicCharter.ASSIGNMENT);
            }
            worker = resident.getUUID();
            data.putUUID(CivicCharter.ASSIGNMENT, counterId);
            setChanged();
            return true;
        }

        private Villager resident(ServerLevel server) {
            if (worker == null || !(server.getEntity(worker) instanceof Villager villager)
                    || !CivicCharter.eligible(villager, owner)
                    || !villager.getPersistentData().hasUUID(CivicCharter.ASSIGNMENT)
                    || !counterId.equals(villager.getPersistentData().getUUID(CivicCharter.ASSIGNMENT))
                    || villager.blockPosition().distSqr(worldPosition) > REACH * REACH) return null;
            return villager;
        }

        private static void tick(Level level, BlockPos pos, BlockState state, Tile tile) {
            if (!(level instanceof ServerLevel server) || tile.worker == null
                    || Math.floorMod(server.getGameTime() + pos.asLong(), 100) != 0
                    || !HabitatCivic.livable(server, pos.above())) return;
            Villager resident = tile.resident(server);
            if (resident == null || resident.isSleeping() || resident.getTradingPlayer() != null
                    || !HabitatCivic.livable(server, resident.blockPosition().above())) return;
            if (resident.blockPosition().distSqr(pos) <= 9) {
                tile.cook();
            } else if (resident.getType() == net.minecraft.world.entity.EntityType.VILLAGER
                    && resident.getNavigation().isDone()
                    && !resident.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET)) {
                tile.invite(server, resident);
            }
        }

        private void invite(ServerLevel server, Villager resident) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos feet = worldPosition.relative(direction);
                if (server.hasChunkAt(feet) && server.isEmptyBlock(feet) && server.isEmptyBlock(feet.above())
                        && server.getBlockState(feet.below()).isFaceSturdy(server, feet.below(), Direction.UP)
                        && HabitatCivic.livable(server, feet.above())) {
                    resident.getBrain().setMemoryWithExpiry(MemoryModuleType.WALK_TARGET,
                            new WalkTarget(feet, .55f, 1), 120L);
                    return;
                }
            }
        }

        boolean cook() {
            if (!isCrop(inventory.getStackInSlot(CROP_SLOT)) || inventory.getStackInSlot(CROP_SLOT).getCount() < 2
                    || servingsOfHeat <= 0 && !isFuel(inventory.getStackInSlot(FUEL_SLOT))) return false;
            var ration = new ItemStack(HabitatCivic.RATION.get());
            if (!inventory.insertItem(RATION_SLOT, ration, true).isEmpty()) return false;
            if (servingsOfHeat <= 0) {
                inventory.extractItem(FUEL_SLOT, 1, false);
                servingsOfHeat = MEALS_PER_FUEL;
            }
            inventory.extractItem(CROP_SLOT, 2, false);
            inventory.insertItem(RATION_SLOT, ration, false);
            servingsOfHeat--;
            setChanged();
            return true;
        }

        private Component status(ServerLevel server) {
            var resident = resident(server);
            Component name = resident == null ? Component.translatable("immersiveastra.habitat_civic.no_worker") : resident.getName();
            return Component.translatable("immersiveastra.habitat_civic.counter_status", name,
                    inventory.getStackInSlot(CROP_SLOT).getCount(), inventory.getStackInSlot(FUEL_SLOT).getCount(),
                    inventory.getStackInSlot(RATION_SLOT).getCount());
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
            return cap == ForgeCapabilities.ITEM_HANDLER ? itemCap.cast() : super.getCapability(cap, side);
        }

        @Override public void invalidateCaps() { super.invalidateCaps(); itemCap.invalidate(); }
        @Override public void reviveCaps() { super.reviveCaps(); itemCap = LazyOptional.of(() -> automation); }

        @Override public void load(CompoundTag tag) {
            super.load(tag);
            if (tag.hasUUID("CounterId")) counterId = tag.getUUID("CounterId");
            owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
            worker = tag.hasUUID("Worker") ? tag.getUUID("Worker") : null;
            servingsOfHeat = net.minecraft.util.Mth.clamp(tag.getInt("Heat"), 0, MEALS_PER_FUEL);
            if (tag.contains("Inventory")) inventory.deserializeNBT(tag.getCompound("Inventory"));
        }

        @Override protected void saveAdditional(CompoundTag tag) {
            super.saveAdditional(tag);
            tag.putUUID("CounterId", counterId);
            if (owner != null) tag.putUUID("Owner", owner);
            if (worker != null) tag.putUUID("Worker", worker);
            tag.putInt("Heat", servingsOfHeat);
            tag.put("Inventory", inventory.serializeNBT());
        }
    }
}
