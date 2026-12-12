package cn.minerealms.ImmersiveAstra.environment.settlement;

import net.neoforged.neoforge.capabilities.Capabilities;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.environment.HabitatGtPower;
import cn.minerealms.ImmersiveAstra.environment.equipment.HabitatEquipment;
import cn.minerealms.ImmersiveAstra.lunar.LunarSystems;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;



import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;

public final class HabitatService extends BaseEntityBlock {
    @Override protected com.mojang.serialization.MapCodec<HabitatService> codec() {
        return simpleCodec(HabitatService::new);
    }

    private static final TagKey<Fluid> OXYGEN = TagKey.create(Registries.FLUID, HabitatCivic.id("habitat_civic_oxygen"));
    private static final long VOLTAGE = 512;
    private static final int REQUEST_CHARGE = (int) (EvaSuitPower.CAPACITY / 4);
    private static final int OXYGEN_TANK = 18_000;

    HabitatService(Properties properties) { super(properties); }

    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Tile(pos, state); }

    @Override
    public InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                 BlockHitResult hit) {
        InteractionHand hand = InteractionHand.MAIN_HAND;
        ItemStack held = player.getItemInHand(hand);
        boolean gear = HabitatEquipment.isRechargeable(held);
        if (!held.isEmpty() && !gear && !(held.getItem() instanceof EvaSuitItem) && !held.is(LunarSystems.SUPPLY_CARTRIDGE.get())) {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer actor)
                || !(level.getBlockEntity(pos) instanceof Tile tile)) return InteractionResult.sidedSuccess(level.isClientSide);
        if (!HabitatCivic.livable(server, pos.above()) || !HabitatCivic.livable(server, actor.blockPosition().above())) {
            actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.unsafe_service"), true);
        } else if (held.is(LunarSystems.SUPPLY_CARTRIDGE.get())) {
            int inserted = held.getCount() - tile.cartridges.insertItem(0, held.copy(), false).getCount();
            if (!actor.getAbilities().instabuild) held.shrink(inserted);
            actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.cartridges",
                    tile.cartridges.getStackInSlot(0).getCount()), true);
        } else if (gear) {
            int charged = tile.charge(held);
            actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.gear_charged",
                    charged, tile.power.getEnergyStored()), true);
            if (charged > 0) actor.getInventory().setChanged();
        } else {
            ItemStack suit = held.isEmpty() ? actor.getItemBySlot(EquipmentSlot.CHEST) : held;
            ServiceResult serviced = tile.service(suit);
            if (serviced.chargeEu() > 0 || serviced.seconds() > 0) {
                actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.serviced",
                        serviced.chargeEu(), serviced.seconds()), true);
                actor.getInventory().setChanged();
            } else {
                actor.displayClientMessage(Component.translatable("immersiveastra.habitat_civic.reserves",
                        tile.power.getEnergyStored(), tile.oxygen.getFluidAmount(), tile.cartridges.getStackInSlot(0).getCount()), true);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState after, boolean moving) {
        if (!state.is(after.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof Tile tile) {
            var stored = tile.cartridges.getStackInSlot(0);
            if (!stored.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stored.copy());
        }
        super.onRemove(state, level, pos, after, moving);
    }

    record ServiceResult(int chargeEu, int seconds) {}

    public static final class Tile extends BlockEntity {
        private final BufferedPower power = new BufferedPower();
        private final FluidTank oxygen = new FluidTank(OXYGEN_TANK, HabitatService.Tile::acceptsOxygen) {
            @Override protected void onContentsChanged() { setChanged(); }
        };
        private final ItemStackHandler cartridges = new ItemStackHandler(1) {
            @Override public boolean isItemValid(int slot, ItemStack stack) { return stack.is(LunarSystems.SUPPLY_CARTRIDGE.get()); }
            @Override protected void onContentsChanged(int slot) { setChanged(); }
        };

        Tile(BlockPos pos, BlockState state) { super(HabitatCivic.SERVICE_TILE.get(), pos, state); }

        private static boolean acceptsOxygen(FluidStack stack) {
            return !stack.isEmpty() && stack.getFluid().builtInRegistryHolder().is(OXYGEN);
        }

        private static boolean hasGregTech() { return ModList.get().isLoaded("gtceu"); }

        private static int powerRatio() { return hasGregTech() ? HabitatGtPower.ratio() : 4; }

        private int charge(ItemStack device) {
            int offered = (int) Math.min(power.getEnergyStored(), (long) REQUEST_CHARGE * powerRatio());
            int received = HabitatEquipment.recharge(device, offered, false);
            power.consume(received);
            return received;
        }

        ServiceResult service(ItemStack suit) {
            if (!(suit.getItem() instanceof EvaSuitItem) || suit.getCount() != 1) return new ServiceResult(0, 0);
            int chargeEu = charge(suit) / powerRatio();
            int used = LunarEVA.CAPACITY_SECONDS - LunarEVA.remainingSeconds(suit);
            int seconds = 0;
            if (used > 0) {
                if (oxygen.getFluidAmount() < used && !cartridges.extractItem(0, 1, false).isEmpty()) {
                    seconds = used;
                } else {
                    seconds = oxygen.drain(used, FluidAction.EXECUTE).getAmount();
                }
            }
            int nowUsed = used - seconds;
            if (seconds > 0) net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA,suit, data -> data.putInt("UsedSeconds", nowUsed));
            return new ServiceResult(chargeEu, seconds);
        }

        @Override protected void loadAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.loadAdditional(tag, registries);
            power.read(tag.getInt("ReserveFE"));
            oxygen.readFromNBT(registries, tag.getCompound("Oxygen"));
            if (!acceptsOxygen(oxygen.getFluid())) oxygen.setFluid(FluidStack.EMPTY);
            if (tag.contains("Cartridges")) cartridges.deserializeNBT(registries, tag.getCompound("Cartridges"));
        }

        @Override protected void saveAdditional(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            tag.putInt("ReserveFE", power.getEnergyStored());
            tag.put("Oxygen", oxygen.writeToNBT(registries, new CompoundTag()));
            tag.put("Cartridges", cartridges.serializeNBT(registries));
        }

        private final class BufferedPower extends EnergyStorage {
            BufferedPower() {
                super((int) Math.min(Integer.MAX_VALUE, EvaSuitPower.CAPACITY * powerRatio()),
                        (int) Math.min(Integer.MAX_VALUE, VOLTAGE * powerRatio()), 0);
            }
            @Override public int receiveEnergy(int amount, boolean simulate) {
                if (amount <= 0) return 0;
                int received = super.receiveEnergy(amount, simulate);
                if (!simulate && received > 0) setChanged();
                return received;
            }
            void consume(int amount) {
                if (amount > 0) {
                    energy -= amount;
                    setChanged();
                }
            }
            void read(int amount) { energy = Mth.clamp(amount, 0, capacity); }
        }
    }
    public static void capabilities(net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, HabitatCivic.SERVICE_TILE.get(), (be, side) -> be.power);
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, HabitatCivic.SERVICE_TILE.get(), (be, side) -> be.oxygen);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, HabitatCivic.SERVICE_TILE.get(), (be, side) -> be.cartridges);
        event.registerBlockEntity(com.gregtechceu.gtceu.api.capability.GTCapability.CAPABILITY_ENERGY_CONTAINER,
                HabitatCivic.SERVICE_TILE.get(), (be, side) -> HabitatGtPower.create(be, be.power, VOLTAGE));
    }
}
