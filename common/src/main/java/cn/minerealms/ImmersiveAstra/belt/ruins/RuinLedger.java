package cn.minerealms.ImmersiveAstra.belt.ruins;

import cn.minerealms.ImmersiveAstra.expedition.BeltField;
import cn.minerealms.ImmersiveAstra.expedition.ExpeditionPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import static cn.minerealms.ImmersiveAstra.belt.ruins.RuinLayout.*;

public abstract class RuinLedger extends SavedData {
    private static final Map<String, Supplier<? extends Block>> BLOCKS = new LinkedHashMap<>();
    private static final List<Supplier<? extends Item>> ITEMS = new ArrayList<>();

    private static final class Instrument extends Block {
        Instrument(Properties settings) {
            super(settings.lightLevel(s->s.getValue(BlockStateProperties.LIT)?11:5));
            registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT,false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> state) {
            state.add(BlockStateProperties.LIT);
        }
    }

    static void registerParts(BiFunction<String,Supplier<Block>,Supplier<? extends Block>> blocks,
                              BiFunction<String,Supplier<Item>,Supplier<? extends Item>> items) {
        for (var id : PARTS) {
            var ref = blocks.apply(id, () -> {
                var props = Block.Properties.of().sound(SoundType.METAL).strength(3,6)
                        .pushReaction(PushReaction.BLOCK);
                if (CURTAIN.equals(id)) props.noCollission().noOcclusion().lightLevel(s -> 9);
                if (TRUSS.equals(id)) props.noOcclusion();
                if (FUSE.equals(id) || WINCH.equals(id) || PROBE.equals(id) || RADIO.equals(id))
                    return new Instrument(props);
                return new Block(props);
            });
            BLOCKS.put(id,ref);
            ITEMS.add(items.apply(id, () -> new BlockItem(ref.get(),new Item.Properties())));
        }
    }

    public static void display(CreativeModeTab.Output output) {
        ITEMS.forEach(item -> output.accept(item.get()));
    }

    public static Block block(String id) { return BLOCKS.get(id).get(); }

    static Block part(String id) {
        return id.startsWith("belt_") ? block(id) : ExpeditionPlatform.block(id);
    }

    // All progress belongs to the original site, never to a dropped block or an individual player.
    private final Map<Long,Integer> flags = new HashMap<>();
    private final Map<Long,BlockPos> airByChunk = new HashMap<>();

    private static long key(BeltField.Rock r) { return BlockPos.asLong(r.x(),r.y(),r.z()); }

    int state(BeltField.Rock r) { return flags.getOrDefault(key(r),0); }

    void commit(BeltField.Rock r,int mask) {
        long key = key(r);
        int prior = flags.getOrDefault(key,0);
        if ((prior & mask)==mask) return;
        flags.put(key,prior | mask);
        if ((mask & AIR)!=0) index(BlockPos.of(key));
        setDirty();
    }

    private void index(BlockPos origin) {
        for (int x : new int[]{-2,2}) for (int z : new int[]{-14,-10})
            airByChunk.put(ChunkPos.asLong(origin.offset(x,0,z)),origin);
    }

    // Only restored shelters contribute to this index. Never load a remote chunk to grant oxygen.
    boolean pressurized(ServerLevel level,BlockPos pos) {
        if (airByChunk.isEmpty()) return false;
        var origin = airByChunk.get(ChunkPos.asLong(pos));
        if (origin==null) return false;
        var local = pos.subtract(origin);
        if (Math.abs(local.getX())>2 || local.getZ()<-14 || local.getZ()>-10
                || local.getY()<0 || local.getY()>3) return false;
        var cell = new BlockPos.MutableBlockPos();
        for (int x=-3;x<=3;x++) for (int z=-15;z<=-9;z++) for(int y=-1;y<=4;y++) {
            String id=seal(Math.abs(x),y,z);
            if (id==null) continue;
            cell.setWithOffset(origin,x,y,z);
            if (!level.hasChunkAt(cell) || !level.getBlockState(cell).is(part(id))) return false;
        }
        return true;
    }

    void restore(CompoundTag tag) {
        long[] sites = tag.getLongArray("Centers");
        byte[] states = tag.getByteArray("Tasks");
        if (sites.length!=states.length) throw new IllegalStateException("Corrupt belt site ledger");
        for (int i=0;i<sites.length;i++) {
            flags.put(sites[i], Byte.toUnsignedInt(states[i]));
            if ((states[i]&AIR)!=0) index(BlockPos.of(sites[i]));
        }
    }

    CompoundTag persist(CompoundTag tag) {
        long[] sites = new long[flags.size()];
        byte[] states = new byte[sites.length];
        int i=0;
        for(var entry : flags.entrySet()) {
            sites[i] = entry.getKey();
            states[i++] = entry.getValue().byteValue();
        }
        tag.putLongArray("Centers",sites);
        tag.putByteArray("Tasks",states);
        return tag;
    }
}
