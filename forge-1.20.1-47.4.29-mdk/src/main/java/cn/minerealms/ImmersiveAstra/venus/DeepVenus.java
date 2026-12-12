package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import java.util.Locale;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

final class DeepVenus {
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ExampleMod.MODID);
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ExampleMod.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ExampleMod.MODID);

    enum Kind {
        WELL_PATROL(36, .65f, 1.9f, Resonance.WARD),
        LIGHT_GATHERER(28, .6f, 1.85f, Resonance.LENS),
        SILENT_PRIEST(44, .65f, 1.95f, Resonance.BELL),
        ECHO_GUARD(52, .8f, 2.05f, Resonance.SEAL),
        BLIND_PRELATE(160, 1.5f, 2.95f, null),
        MIRROR_MOTH(18, .95f, .72f, null),
        RIFT_BORER(32, 1.1f, .85f, null),
        WELL_LISTENER(48, 1.35f, 1.8f, null);

        final int health;
        final Resonance focus;
        final String id;
        final RegistryObject<EntityType<VenusActor>> type;

        Kind(int health, float width, float height, Resonance focus) {
            this.health = health;
            this.focus = focus;
            id = name().toLowerCase(Locale.ROOT);
            type = ENTITIES.register(id, () -> EntityType.Builder.<VenusActor>of(
                    (t, level) -> friendly() ? new VenusActor(t, level, this) : new VenusActor.Foe(t, level, this),
                    friendly() ? MobCategory.CREATURE : MobCategory.MONSTER).sized(width, height)
                    .fireImmune().clientTrackingRange(8).build(VenusContent.id(id).toString()));
        }

        boolean friendly() { return this == WELL_PATROL || this == LIGHT_GATHERER; }
        boolean wild() { return this == MIRROR_MOTH || this == RIFT_BORER || this == WELL_LISTENER; }
    }

    static final RegistryObject<Item> PASS = item("well_pass");
    static final RegistryObject<Item> CLAPPER = item("cracked_clapper");
    static final RegistryObject<Item> SHARD = item("echo_shard");
    static final RegistryObject<Block> TILE = tile("well_tile", false);
    static final RegistryObject<Block> BAND = tile("well_frieze", false);
    static final RegistryObject<Block> LIGHT = tile("well_lantern", true);
    static final RegistryObject<Block> GLASS = tile("prism_glass", true);
    static final RegistryObject<Block> CHANT = tile("chant_brick", false);
    static final RegistryObject<Block> CONDUIT = tile("well_conduit", false);
    static final RegistryObject<Block> SURVEY = anchor("prism_station");
    static final RegistryObject<Block> CHOIR = anchor("rift_chime");
    static final RegistryObject<Block> ALTAR = anchor("blind_well");
    static final RegistryObject<Block> AMBER = anchor("amber_resonator");
    static final RegistryObject<Block> SLATE = anchor("slate_resonator");
    static final RegistryObject<Block> NICKEL = anchor("nickel_resonator");

    private static RegistryObject<Item> item(String id) {
        return ITEMS.register(id, () -> new Item(new Item.Properties()));
    }

    private static RegistryObject<Block> anchor(String id) {
        return BLOCKS.register(id, Resonator::new);
    }

    private static RegistryObject<Block> tile(String id, boolean light) {
        var block = BLOCKS.register(id, () -> new Block(BlockBehaviour.Properties.copy(Blocks.DEEPSLATE_BRICKS)
                .lightLevel(state -> light ? 14 : 0)));
        ITEMS.register(id, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    static void register(IEventBus bus) {
        Kind.values();
        Resonance.values();
        BLOCKS.register(bus);
        ENTITIES.register(bus);
        ITEMS.register(bus);
        bus.addListener((net.minecraftforge.event.entity.EntityAttributeCreationEvent event) -> {
            for (var kind : Kind.values()) event.put(kind.type.get(), VenusActor.attributes(kind).build());
        });
    }

    static void display(CreativeModeTab.Output output) {
        ITEMS.getEntries().forEach(entry -> output.accept(entry.get()));
    }

    private DeepVenus() {}
}
