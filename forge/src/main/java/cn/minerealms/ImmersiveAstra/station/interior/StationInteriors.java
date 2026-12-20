package cn.minerealms.ImmersiveAstra.station.interior;

import cn.minerealms.ImmersiveAstra.station.TerminalService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import java.util.function.Supplier;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

public final class StationInteriors {
    private static final String ID="station_terminal";
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"immersiveastra");
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"immersiveastra");
    private static final DeferredRegister<BlockEntityType<?>> TYPES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"immersiveastra");
    public static final Supplier<InteriorTerminal> TERMINAL=BLOCKS.register(ID,WallUnit::new);
    public static final Supplier<BlockEntityType<TerminalEntity>> TERMINAL_ENTITY=TYPES.register(ID,
            ()->BlockEntityType.Builder.of(TerminalEntity::new,TERMINAL.get()).build(null));
    public static final java.util.List<Supplier<Item>> PARTS=new java.util.ArrayList<>();
    public static void register(IEventBus bus) {
        for(int i=0;i<7;i++) {
            int k=i;
            PARTS.add(ITEMS.register(i==0?ID:ID+"_"+i,()->new InteriorTerminal.ModuleItem(TERMINAL.get(),k)));
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
    }
    private static final class WallUnit extends InteriorTerminal {
        @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if(state.getValue(KIND)==6)return InteractionResult.PASS;
            if(player instanceof ServerPlayer server)TerminalService.open(server,pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        @Override public net.minecraft.world.item.ItemStack getCloneItemStack(net.minecraft.world.level.BlockGetter level, BlockPos pos, BlockState state) {
            return new net.minecraft.world.item.ItemStack(PARTS.get(state.getValue(KIND)).get());
        }
    }
}
