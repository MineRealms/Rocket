package cn.minerealms.ImmersiveAstra.frontier.luna;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class LunarResonance {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);

    static final DeferredHolder<Block, Block> HEART = BLOCKS.register("lunar_sounding_table", ResonanceNode::new);
    static final DeferredHolder<Block, Block> FORK = BLOCKS.register("lunar_tuning_fork", ResonanceNode::new);
    static final DeferredHolder<Block, Block> RELAY = BLOCKS.register("lunar_district_relay", ResonanceNode::new);
    static final DeferredHolder<Block, Block> ATLAS = BLOCKS.register("lunar_city_atlas", ResonanceNode::new);
    static final DeferredHolder<Block, Block> BENCH = BLOCKS.register("lunar_xenobotany_bench", ResonanceNode.Bench::new);
    static final DeferredHolder<Block, Block> CHIME = souvenir("lunar_chime", LunarChime::new);
    static final ResourceLocation WHISTLE = id("lunar_echo_whistle");
    static final ResourceLocation SHARD = id("singing_lunar_shard");

    private LunarResonance() {}

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, path);
    }

    private static DeferredHolder<Block, Block> souvenir(String name, Supplier<Block> creator) {
        var block = BLOCKS.register(name, creator);
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
        return block;
    }

    public static void register(IEventBus bus) {
        souvenir("lunar_harmonic_inlay", () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.DEEPSLATE_TILES)));
        souvenir("lunar_glasswave", () -> new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.CALCITE)
                .requiresCorrectToolForDrops().lightLevel(s -> 10)));
        BLOCKS.register(bus);
        ITEMS.register(bus);
    }

    public static void displayItems(CreativeModeTab.Output output) {
        if (ModList.get().isLoaded("gcyr")) ITEMS.getEntries().forEach(entry -> output.accept(entry.get()));
    }

    static Component message(String key, Object... args) {
        return Component.translatable("lunar_resonance.immersiveastra." + key, args);
    }

    static void play(ServerLevel level, BlockPos pos, int note) {
        float pitch = switch (note) {
            case 0 -> 0.75f;
            case 1 -> 0.945f;
            case 2 -> 1.125f;
            default -> 1.5f;
        };
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.1f, pitch);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX()+.5, pos.getY()+1.1, pos.getZ()+.5, 6, .18, .1, .18, .025);
    }
}
