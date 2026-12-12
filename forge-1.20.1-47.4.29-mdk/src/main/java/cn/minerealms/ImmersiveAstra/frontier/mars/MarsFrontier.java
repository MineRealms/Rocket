package cn.minerealms.ImmersiveAstra.frontier.mars;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class MarsFrontier {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);

    static final RegistryObject<Block> BOARD = tile("ledger", 5);
    static final RegistryObject<Block> FLOOR = tile("paver", 0);
    static final RegistryObject<Block> LAMP = tile("sunstone", 15);
    static final RegistryObject<Block> EMBLEM = tile("charter", 10);
    static final RegistryObject<Block> FRIEZE = tile("frieze", 0);
    static final RegistryObject<Block> PILLAR = tile("pillar", 0);
    static final RegistryObject<Block> CHANNEL = tile("channel", 5);
    static final RegistryObject<Block> SALT = tile("salt_mosaic", 0);
    static final RegistryObject<Block> KILN = tile("kiln_face", 10);
    static final RegistryObject<Block> LINEN = tile("awning", 0);
    static final RegistryObject<Item> MARK = part("mark");
    static final RegistryObject<Item> FRUIT_CASE = part("fruit_case");
    static final RegistryObject<Item> PRESERVES = part("preserves");
    static final RegistryObject<Item> AMPHORA = part("amphora");

    static final RegistryObject<EntityType<GuildTrader>> GROWER = citizen("grower");
    static final RegistryObject<EntityType<GuildTrader>> BRINE = citizen("brinemaster");
    static final RegistryObject<EntityType<GuildTrader>> KILNER = citizen("ceramist");
    static final RegistryObject<EntityType<GuildTrader>> COURIER = citizen("waymaster");
    static final List<RegistryObject<EntityType<GuildTrader>>> GUILDS = List.of(GROWER, BRINE, KILNER, COURIER);
    static final RegistryObject<EntityType<VaultWarden>> WARDEN = ENTITIES.register("mars_city_warden",
            () -> EntityType.Builder.of(VaultWarden::new, MobCategory.CREATURE).sized(1.15f, 2.18f)
                    .clientTrackingRange(10).build(ExampleMod.MODID + ":mars_city_warden"));

    private MarsFrontier() {}

    static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(ExampleMod.MODID, name);
    }

    private static RegistryObject<EntityType<GuildTrader>> citizen(String name) {
        return ENTITIES.register("mars_city_" + name, () -> EntityType.Builder.of(GuildTrader::new, MobCategory.CREATURE)
                .sized(.66f, 1.87f).clientTrackingRange(9).build(ExampleMod.MODID + ":mars_city_" + name));
    }

    private static RegistryObject<Item> part(String name) {
        return ITEMS.register("mars_city_" + name, () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<Block> tile(String name, int light) {
        String path = "mars_city_" + name;
        RegistryObject<Block> block = BLOCKS.register(path, () -> {
            var properties = BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE)
                    .requiresCorrectToolForDrops().strength(2.8f, 6).lightLevel(state -> light);
            return name.equals("ledger") ? new Ledger(properties) : new Block(properties);
        });
        ITEMS.register(path, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(MarsFrontier::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        for (var guild : GUILDS) event.put(guild.get(), GuildTrader.attributes().build());
        event.put(WARDEN.get(), VaultWarden.attributes().build());
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (ModList.get().isLoaded("gcyr")) ITEMS.getEntries().forEach(item -> output.accept(item.get()));
    }

    static Component message(String name, Object... args) {
        return Component.translatable("mars_city.immersiveastra." + name, args);
    }

    private static final class Ledger extends Block {
        Ledger(Properties properties) { super(properties); }

        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                               InteractionHand hand, BlockHitResult hit) {
            if (!level.isClientSide && !player.isSpectator()) GuildRecord.consult(player, player.getItemInHand(hand));
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
