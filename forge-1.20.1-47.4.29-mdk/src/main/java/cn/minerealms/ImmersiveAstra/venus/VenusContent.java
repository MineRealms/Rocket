package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.SpawnPlacementRegisterEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = ExampleMod.MODID)
public final class VenusContent {
    public static final ResourceKey<Level> VENUS = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath("gcyr", "venus"));
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);

    public static final RegistryObject<Item> EARTH_SAMPLE = ITEMS.register("earth_biosample", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> EXCHANGE_VOUCHER =
            ITEMS.register("venus_exchange_voucher", () -> new Item(new Item.Properties()));
    public static final RegistryObject<EntityType<VenusResident>> RESIDENT = ENTITIES.register("venus_resident",
            () -> EntityType.Builder.of(VenusResident::new, MobCategory.CREATURE).sized(0.62f, 1.85f)
                    .fireImmune().clientTrackingRange(6).build(id("venus_resident").toString()));
    static final RegistryObject<ForgeSpawnEggItem> RESIDENT_SPAWN_EGG = ITEMS.register("venus_resident_spawn_egg",
            () -> new ForgeSpawnEggItem(RESIDENT, 0xd99544, 0x463126, new Item.Properties()));
    public static final RegistryObject<EntityType<SulfurGlider>> GLIDER = ENTITIES.register("sulfur_glider",
            () -> EntityType.Builder.of(SulfurGlider::new, MobCategory.MONSTER).sized(1.1f, 0.62f)
                    .fireImmune().clientTrackingRange(8).updateInterval(2).build(id("sulfur_glider").toString()));

    public static EntityType<? extends net.minecraft.world.entity.Mob> mirrorMoth() {
        return DeepVenus.Kind.MIRROR_MOTH.type.get();
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        ENTITIES.register(bus);
        VenusUnderground.register(bus);
        DeepVenus.register(bus);
        VenusGlazeworks.register(bus);
        bus.addListener(VenusContent::attributes);
        bus.addListener(VenusContent::placements);
        bus.addListener(VenusContent::addSpawnEgg);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        output.accept(EARTH_SAMPLE.get());
        output.accept(EXCHANGE_VOUCHER.get());
        output.accept(RESIDENT_SPAWN_EGG.get());
        VenusUnderground.displayItems(output);
        DeepVenus.display(output);
        VenusGlazeworks.display(output);
    }

    private static void addSpawnEgg(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.SPAWN_EGGS)) event.accept(RESIDENT_SPAWN_EGG.get());
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(RESIDENT.get(), VenusResident.attributes().build());
        event.put(GLIDER.get(), SulfurGlider.attributes().build());
    }

    private static void placements(SpawnPlacementRegisterEvent event) {
        event.register(GLIDER.get(), SpawnPlacements.Type.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                (type, access, reason, pos, random) -> {
                    var level = access.getLevel();
                    boolean surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) - 2 <= pos.getY();
                    return level.dimension().equals(VENUS) && reason == MobSpawnType.NATURAL
                            && level.getDifficulty() != Difficulty.PEACEFUL
                            && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                            && surface && access.canSeeSky(pos) && random.nextInt(36) == 0
                            && level.getEntities(type, new AABB(pos).inflate(64, 72, 64), SulfurGlider::isAlive).size() < 2;
                }, SpawnPlacementRegisterEvent.Operation.REPLACE);
    }

    @SubscribeEvent public static void collectEarthSample(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        var level = event.getLevel();
        var leaves = level.getBlockState(event.getPos());
        if (event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(Items.GLASS_BOTTLE)
                || !level.dimension().equals(Level.OVERWORLD) || player.isSpectator()
                || !leaves.is(BlockTags.LEAVES) || !leaves.hasProperty(BlockStateProperties.PERSISTENT)
                || leaves.getValue(BlockStateProperties.PERSISTENT) || player.getCooldowns().isOnCooldown(Items.GLASS_BOTTLE))
            return;

        if (player instanceof ServerPlayer) {
            player.setItemInHand(event.getHand(), ItemUtils.createFilledResult(event.getItemStack(), player, new ItemStack(EARTH_SAMPLE.get())));
            player.getCooldowns().addCooldown(Items.GLASS_BOTTLE, 20);
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void finishSleep(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !VENUS.equals(level.dimension())) return;

        // The overworld may already have skipped the night earlier in this server tick.
        level.updateSkyBrightness();
        if (level.isDay()) return;

        // Dimensions that use DerivedLevelData read the overworld clock but cannot write it.
        var overworld = level.getServer().overworld();
        if (event.getNewTime() > overworld.getDayTime()) overworld.setDayTime(event.getNewTime());
    }

    static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, name);
    }

    private VenusContent() {}
}
