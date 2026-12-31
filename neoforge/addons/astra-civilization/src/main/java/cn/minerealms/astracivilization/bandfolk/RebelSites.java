package cn.minerealms.astracivilization.bandfolk;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

final class RebelSites {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Bandfolk.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Bandfolk.ID);
    private static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Bandfolk.ID);
    private static final DeferredRegister<StructureProcessorType<?>> PROCESSORS =
            DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, Bandfolk.ID);
    static final DeferredHolder<Block, Block> BRICK = BLOCKS.register("fortress_bricks",
            () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.OBSIDIAN)));
    static final DeferredHolder<Item, Item> BRICK_ITEM = ITEMS.register("fortress_bricks",
            () -> new BlockItem(BRICK.get(), new Item.Properties()));
    private static final DeferredHolder<StructureType<?>, StructureType<Mountain>> MOUNTAIN =
            TYPES.register("mountain_base", () -> () -> Mountain.CODEC);
    private static final DeferredHolder<StructureProcessorType<?>, StructureProcessorType<Workshop>> WORKSHOP =
            PROCESSORS.register("prison_workshop", () -> () -> Workshop.CODEC);

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        PROCESSORS.register(bus);
    }

    // Saved deployment orders are consumed once; dismounted crew do not duplicate vehicles.
    static void deploy(ServerLevel level, RebelEntity rebel, String station) {
        boolean gun = station.equals("gun");
        if (!gun && !station.equals("yard") && !station.equals("patrol")) return;
        var id = ResourceLocation.fromNamespaceAndPath("immersiveastra", gun ? "ground_machine_gun" : "armored_vehicle");
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(id)) return;
        var type = BuiltInRegistries.ENTITY_TYPE.get(id);
        var mount = type == null ? null : type.create(level);
        if (mount == null) return;
        var pos = rebel.blockPosition();
        boolean patrol = station.equals("patrol");
        boolean eastWest = patrol && level.getBlockState(pos.below().east(3)).is(Blocks.YELLOW_TERRACOTTA);
        mount.moveTo(pos, eastWest ? -90 : 0, 0);
        if (patrol) mount.addTag(eastWest ? "bandfolk_patrol_x" : "bandfolk_patrol_z");
        if (!level.noCollision(mount) || !level.addFreshEntity(mount)) return;
        if (!rebel.startRiding(mount, true)) mount.discard();
    }

    // Match the 41 x 41 template entrance to a dry downhill face.
    static final class Mountain extends Structure {
        static final MapCodec<Mountain> CODEC = simpleCodec(Mountain::new);
        Mountain(StructureSettings settings) { super(settings); }
        @Override public StructureType<?> type() { return MOUNTAIN.get(); }

        private static int height(GenerationContext context, BlockPos p) {
            return context.chunkGenerator().getBaseHeight(p.getX(), p.getZ(), Heightmap.Types.OCEAN_FLOOR_WG,
                    context.heightAccessor(), context.randomState());
        }

        @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
            var center = context.chunkPos().getMiddleBlockPosition(0);
            int ridge = height(context, center);
            var pool = context.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL)
                    .getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.TEMPLATE_POOL,
                            ResourceLocation.fromNamespaceAndPath(Bandfolk.ID, "mountain_base")));
            for (var rotation : Rotation.getShuffled(context.random())) {
                int road = height(context, center.offset(new BlockPos(0, 0, -14).rotate(rotation)));
                if (road <= context.chunkGenerator().getSeaLevel() || ridge < road + 8) continue;
                int rear = height(context, center.offset(new BlockPos(0, 0, 14).rotate(rotation)));
                if (rear < road + 8) continue;
                var element = pool.getRandomTemplate(context.random());
                var origin = center.offset(new BlockPos(-20, road - 5, -20).rotate(rotation));
                var manager = context.structureTemplateManager();
                var piece = new PoolElementStructurePiece(manager, element, origin, 1, rotation,
                        element.getBoundingBox(manager, origin, rotation), JigsawStructure.DEFAULT_LIQUID_SETTINGS);
                return Optional.of(new GenerationStub(center.atY(ridge), builder -> builder.addPiece(piece)));
            }
            return Optional.empty();
        }
    }

    static final class Workshop extends StructureProcessor {
        static final Workshop INSTANCE = new Workshop();
        static final MapCodec<Workshop> CODEC = MapCodec.unit(INSTANCE);
        static final String[] COMMON = { "bronze_machine_casing", "steel_machine_casing", "lv_machine_casing",
                "mv_machine_casing", "hv_machine_casing", "steel_pipe_casing", "cupronickel_coil_block",
                "kanthal_coil_block", "solid_machine_casing", "steel_firebox_casing" };
        static final String[] MACHINES = { "lv_wiremill", "lv_lathe", "lv_macerator", "lv_bender" };
        static final String[] RARE = { "iv_machine_casing", "luv_machine_casing", "hssg_coil_block" };

        @Override public StructureTemplate.StructureBlockInfo process(LevelReader level, BlockPos origin, BlockPos pivot,
                StructureTemplate.StructureBlockInfo local, StructureTemplate.StructureBlockInfo placed,
                StructurePlaceSettings settings, StructureTemplate template) {
            String[] options;
            if (placed.state().is(Blocks.BLAST_FURNACE)) options = MACHINES;
            else if (placed.state().is(Blocks.CHISELED_STONE_BRICKS)) options = COMMON;
            else if (placed.state().is(Blocks.LODESTONE))
                options = settings.getRandom(placed.pos()).nextInt(5) == 0 ? RARE : COMMON;
            else return placed;
            var name = options[settings.getRandom(placed.pos()).nextInt(options.length)];
            var key = ResourceLocation.fromNamespaceAndPath("gtceu", name);
            if (!BuiltInRegistries.BLOCK.containsKey(key)) return placed;
            var block = BuiltInRegistries.BLOCK.get(key);
            return new StructureTemplate.StructureBlockInfo(placed.pos(), block.defaultBlockState(), null);
        }

        @Override protected StructureProcessorType<?> getType() { return WORKSHOP.get(); }
    }
}
