package cn.minerealms.ImmersiveAstra.civilization;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.ModList;

final class FieldStation extends Block {
    private static final ResourceLocation THAUMOMETER = ResourceLocation.fromNamespaceAndPath("thaumcraft", "thaumometer");
    private final FieldSite site;

    FieldStation(FieldSite site) {
        super(Properties.ofFullCopy(Blocks.DEEPSLATE_TILES).strength(4).lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? 6 : 0));
        this.site = site;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false).setValue(FieldSite.ANNEX, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.LIT, FieldSite.ANNEX);
    }

    static boolean hasLens(ItemStack stack) {
        return ModList.get().isLoaded("thaumcraft") && THAUMOMETER.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    @Override public ItemInteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server)) return ItemInteractionResult.SUCCESS;
        ItemStack held = player.getItemInHand(hand);
        if (site == FieldSite.CLOISTER && hasLens(held)) {
            server.sendParticles(ParticleTypes.ENCHANT, pos.getX()+0.5, pos.getY()+1.2, pos.getZ()+0.5, 16, 0.45, 0.22, 0.45, 0.04);
            player.displayClientMessage(Component.translatable("field.immersiveastra.lens_hint"), true);
            return ItemInteractionResult.CONSUME;
        }
        if (state.getValue(BlockStateProperties.LIT)) {
            player.displayClientMessage(Component.translatable("field.immersiveastra.ready"), true);
            return ItemInteractionResult.CONSUME;
        }
        boolean activate = switch (site) {
            case CLOISTER -> true;
            case SEISMIC -> held.is(Civilization.STANDARD.get());
            case ICE -> held.is(Items.SNOWBALL);
            case VENT -> level.hasNeighborSignal(pos);
            default -> false;
        };
        if (activate && level.setBlockAndUpdate(pos, state.setValue(BlockStateProperties.LIT, true))) {
            if (site == FieldSite.ICE && !player.getAbilities().instabuild) held.shrink(1);
            server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8F, 0.7F);
            player.displayClientMessage(Component.translatable("field.immersiveastra.ready"), true);
        } else {
            player.displayClientMessage(Component.translatable("field.immersiveastra.hint." + site.id), true);
        }
        return ItemInteractionResult.CONSUME;
    }
}
