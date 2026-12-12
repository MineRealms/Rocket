package cn.minerealms.ImmersiveAstra.environment.equipment;

import net.neoforged.neoforge.capabilities.Capabilities;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;

import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.core.registries.Registries;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class HabitatEquipment {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    public static final java.util.function.Supplier<Item> FRAME = ITEMS.register("habitat_gear_exoskeleton", HabitatArmor::engineeringFrame);
    public static final java.util.function.Supplier<Item> HELMET = ITEMS.register("habitat_gear_expedition_helmet", HabitatArmor::expeditionHelmet);
    public static final java.util.function.Supplier<Item> MONITOR = ITEMS.register("habitat_gear_monitor", FieldTools.Monitor::new);
    public static final java.util.function.Supplier<Item> RESCUE_AIR = ITEMS.register("habitat_gear_emergency_air", FieldTools.EmergencyAir::new);
    public static final java.util.function.Supplier<Item> PULSE = ITEMS.register("habitat_gear_pulse_defender", FieldTools.PulseDefender::new);
    public static final java.util.function.Supplier<Item> TETHER = ITEMS.register("habitat_gear_rescue_tether", FieldTools.RescueTether::new);
    public static final java.util.function.Supplier<Block> FLARE = BLOCKS.register("habitat_gear_rescue_flare", RescueFlare::new);
    private static final java.util.function.Supplier<Item> FLARE_ITEM = ITEMS.register("habitat_gear_rescue_flare",
            () -> new BlockItem(FLARE.get(), new Item.Properties().stacksTo(16)) {
                @Override public void appendHoverText(ItemStack stack, TooltipContext level,
                                                      List<Component> lines, TooltipFlag flag) {
                    lines.add(Component.translatable(getDescriptionId() + ".hint"));
                }
            });

    private static final String EMERGENCY_END = "immersiveastra:habitat_emergency_end";
    static final int EMERGENCY_TICKS = 90 * 20;
    private static final int HEAT_PER_SECOND = 100;
    static final int DIG_COST = 160;
    static final int FALL_COST = 800;

    private HabitatEquipment() {}

    public static void register(IEventBus bus) {
        bus.addListener(HabitatEquipment::capabilities);
        ITEMS.register(bus);
        BLOCKS.register(bus);
    }

    public static List<ItemStack> creativeItems() {
        return List.of(FRAME.get().getDefaultInstance(), HELMET.get().getDefaultInstance(), MONITOR.get().getDefaultInstance(),
                RESCUE_AIR.get().getDefaultInstance(), PULSE.get().getDefaultInstance(), TETHER.get().getDefaultInstance(),
                FLARE_ITEM.get().getDefaultInstance());
    }

    public static void recipes(RecipeOutput provider) {
        if (ModList.get().isLoaded("gtceu")) HabitatEquipmentRecipes.add(provider);
    }

    public static int recharge(ItemStack stack, int maxFe, boolean simulate) {
        if (maxFe <= 0) return 0;
        if (stack.getItem() instanceof EvaSuitItem) {
            int ratio = ModList.get().isLoaded("gtceu") ? GearGtPower.ratio() : 4;
            return (int) EvaSuitPower.receive(stack, maxFe / ratio, simulate) * ratio;
        }
        return GearPower.receive(stack, maxFe, simulate);
    }

    public static boolean isRechargeable(ItemStack stack) {
        return GearPower.capacity(stack) > 0;
    }

    public static boolean oxygenProtected(LivingEntity entity) {
        return entity instanceof ServerPlayer player && emergencySeconds(player) > 0;
    }

    public static boolean thermalProtected(LivingEntity entity) {
        return entity instanceof ServerPlayer player && (emergencySeconds(player) > 0 || coldHelmet(player));
    }

    static boolean activateEmergency(ServerPlayer player) {
        if (Habitats.sample(player.serverLevel(), BlockPos.containing(player.getEyePosition())).breathable()
                || cn.minerealms.ImmersiveAstra.station.StationSystems.breathable(player.serverLevel(), player.blockPosition()) || oxygenProtected(player) || LunarEVA.protectedEntity(player)) return false;
        long end = player.server.overworld().getGameTime() + EMERGENCY_TICKS;
        player.getPersistentData().putLong(EMERGENCY_END, end);
        return true;
    }

    static int emergencySeconds(ServerPlayer player) {
        long ticks = player.getPersistentData().getLong(EMERGENCY_END) - player.server.overworld().getGameTime();
        return (int) ((Math.max(0, Math.min(EMERGENCY_TICKS, ticks)) + 19) / 20);
    }

    private static boolean coldHelmet(ServerPlayer player) {
        var helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!helmet.is(HELMET.get()) || GearPower.stored(helmet) < HEAT_PER_SECOND) return false;
        var atmosphere = Habitats.sample(player.serverLevel(), BlockPos.containing(player.getEyePosition()));
        return atmosphere.temperature() >= -95 && atmosphere.temperature() < 5;
    }

    @SubscribeEvent
    public static void environmentTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || player.tickCount % 20 != 0 || player.isSpectator()) return;
        if (!oxygenProtected(player) && coldHelmet(player) && !LunarEVA.protectedEntity(player)
                && !cn.minerealms.ImmersiveAstra.station.StationSystems.breathable(player.serverLevel(), player.blockPosition())) {
            GearPower.spend(player.getItemBySlot(EquipmentSlot.HEAD), HEAT_PER_SECOND);
        }
    }

    private static boolean supported(BlockState block) {
        return block.is(BlockTags.MINEABLE_WITH_PICKAXE) || block.is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    @SubscribeEvent
    public static void diggingSpeed(PlayerEvent.BreakSpeed event) {
        var player = event.getEntity();
        var frame = player.getItemBySlot(EquipmentSlot.LEGS);
        if (frame.is(FRAME.get()) && supported(event.getState()) && player.onGround()
                && player.getMainHandItem().isCorrectToolForDrops(event.getState())
                && GearPower.stored(frame) >= DIG_COST) {
            event.setNewSpeed(event.getNewSpeed() * 1.35F);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void successfulDig(BlockEvent.BreakEvent event) {
        var player = event.getPlayer();
        var frame = player.getItemBySlot(EquipmentSlot.LEGS);
        if (frame.is(FRAME.get()) && supported(event.getState()) && player.onGround()
                && !player.getAbilities().instabuild && player.getMainHandItem().isCorrectToolForDrops(event.getState())) {
            GearPower.spend(frame, DIG_COST);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stabilizeLanding(LivingFallEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel) || event.getDistance() <= 4) return;
        var frame = event.getEntity().getItemBySlot(EquipmentSlot.LEGS);
        if (frame.is(FRAME.get()) && GearPower.spend(frame, FALL_COST)) {
            event.setDistance(Math.max(0, event.getDistance() - 5F));
        }
    }
    public static void capabilities(net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) {
        for (Item item : java.util.List.of(FRAME.get(), HELMET.get(), PULSE.get(), TETHER.get())) {
            event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, ctx) -> new GearPower.FEInput(stack), item);
            event.registerItem(com.gregtechceu.gtceu.api.capability.GTCapability.CAPABILITY_ELECTRIC_ITEM,
                    (stack, ctx) -> new GearGtPower(stack), item);
        }
    }
}
