package cn.minerealms.ImmersiveAstra.environment.equipment;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.environment.Habitats;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitItem;
import cn.minerealms.ImmersiveAstra.equipment.EvaSuitPower;
import cn.minerealms.ImmersiveAstra.lunar.LunarEVA;
import cn.minerealms.ImmersiveAstra.station.StationService;
import net.minecraft.core.BlockPos;
import net.minecraft.data.recipes.FinishedRecipe;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class HabitatEquipment {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    public static final RegistryObject<Item> FRAME = ITEMS.register("habitat_gear_exoskeleton", HabitatArmor::engineeringFrame);
    public static final RegistryObject<Item> HELMET = ITEMS.register("habitat_gear_expedition_helmet", HabitatArmor::expeditionHelmet);
    public static final RegistryObject<Item> MONITOR = ITEMS.register("habitat_gear_monitor", FieldTools.Monitor::new);
    public static final RegistryObject<Item> RESCUE_AIR = ITEMS.register("habitat_gear_emergency_air", FieldTools.EmergencyAir::new);
    public static final RegistryObject<Item> PULSE = ITEMS.register("habitat_gear_pulse_defender", FieldTools.PulseDefender::new);
    public static final RegistryObject<Item> TETHER = ITEMS.register("habitat_gear_rescue_tether", FieldTools.RescueTether::new);
    public static final RegistryObject<Block> FLARE = BLOCKS.register("habitat_gear_rescue_flare", RescueFlare::new);
    private static final RegistryObject<Item> FLARE_ITEM = ITEMS.register("habitat_gear_rescue_flare",
            () -> new BlockItem(FLARE.get(), new Item.Properties().stacksTo(16)) {
                @Override public void appendHoverText(ItemStack stack, @Nullable Level level,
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
        ITEMS.register(bus);
        BLOCKS.register(bus);
    }

    public static List<ItemStack> creativeItems() {
        return List.of(FRAME.get().getDefaultInstance(), HELMET.get().getDefaultInstance(), MONITOR.get().getDefaultInstance(),
                RESCUE_AIR.get().getDefaultInstance(), PULSE.get().getDefaultInstance(), TETHER.get().getDefaultInstance(),
                FLARE_ITEM.get().getDefaultInstance());
    }

    public static void recipes(Consumer<FinishedRecipe> provider) {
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
                || StationService.habitable(player) || oxygenProtected(player) || LunarEVA.protectedEntity(player)) return false;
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
    public static void environmentTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.tickCount % 20 != 0 || player.isSpectator()) return;
        if (!oxygenProtected(player) && coldHelmet(player) && !LunarEVA.protectedEntity(player)
                && !StationService.habitable(player)) {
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
}
