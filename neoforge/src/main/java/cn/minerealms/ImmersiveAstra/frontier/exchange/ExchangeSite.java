package cn.minerealms.ImmersiveAstra.frontier.exchange;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Saved per Mars world. The marker is the centre tile of the ground floor, independent of rotation. */
final class ExchangeSite {
    static final int RADIUS = 16, UPPER = 7, LOWER = -6;
    final BlockPos center;
    final AABB bounds;
    final SimpleContainer desk, vault;

    // Offsets from the core in the unrotated template. Only saves predating these
    // posts need upgrading. Record individual placements, not the number alive.
    static final List<BlockPos> EXTRA_POSTS = List.of(
            new BlockPos(-4, 2, 11), new BlockPos(4, 2, 11),
            new BlockPos(-4, 8, 8), new BlockPos(4, 8, 8),
            new BlockPos(-4, -5, -5), new BlockPos(4, -5, -5));
    private static final int ALL_POSTS = (1 << EXTRA_POSTS.size()) - 1;
    private int extraPosts = ALL_POSTS;
    private long nextStaffCheck;

    void reinforce(ServerLevel level) {
        if (extraPosts == ALL_POSTS || level.getGameTime() < nextStaffCheck) return;
        nextStaffCheck = level.getGameTime() + 40;
        if (!level.hasChunkAt(center) || !level.getBlockState(center).is(Exchange.CORE.get())) return;
        for (var rotation : Rotation.values()) {
            var lift = center.offset(new BlockPos(0, UPPER, 9).rotate(rotation));
            if (!level.hasChunkAt(lift) || !level.getBlockState(lift).is(Exchange.LIFT.get())) continue;
            var guards = level.getEntities(Exchange.GUARD.get(), bounds, guard -> guard.isAlive());
            for (int i = 0; i < EXTRA_POSTS.size(); i++) {
                if ((extraPosts & (1 << i)) != 0) continue;
                var post = center.offset(EXTRA_POSTS.get(i).rotate(rotation));
                if (!level.isPositionEntityTicking(post) || !level.areEntitiesLoaded(new ChunkPos(post).toLong())) continue;
                if (guards.stream().noneMatch(guard -> post.equals(guard.post()))) {
                    var box = Exchange.GUARD.get().getDimensions().makeBoundingBox(post.getX() + .5, post.getY(), post.getZ() + .5);
                    if (!level.getBlockState(post.below()).isFaceSturdy(level, post.below(), net.minecraft.core.Direction.UP)
                            || !level.noCollision(box) || !level.getEntities(null, box).isEmpty()) continue;
                    var guard = Exchange.GUARD.get().create(level);
                    if (guard == null) continue;
                    guard.moveTo(post, 0, 0);
                    guard.addTag("astra_exchange_staff");
                    if (!level.addFreshEntity(guard)) continue;
                }
                extraPosts |= 1 << i;
                index(level).setDirty();
            }
            return;
        }
    }

    static final class Core extends Block implements EntityBlock {
        Core() { super(Exchange.stone()); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Marker(pos, state); }
    }

    static final class Marker extends BlockEntity {
        Marker(BlockPos pos, BlockState state) { super(Exchange.MARKER.get(), pos, state); }
        @Override public void onLoad() {
            super.onLoad();
            if (level instanceof ServerLevel server && onMars(server)) index(server).register(server, worldPosition);
        }
    }

    static boolean onMars(ServerLevel level) { return level.dimension().location().equals(Exchange.MARS); }

    static Index index(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Index::new, Index::load), "immersiveastra_exchange");
    }

    static ExchangeSite at(ServerLevel level, BlockPos pos) {
        return at(level, pos, false);
    }

    static ExchangeSite at(ServerLevel level, BlockPos pos, boolean includeAirspace) {
        if (!onMars(level)) return null;
        var site = index(level).chunks.get(new ChunkPos(pos).toLong());
        if (site == null) return null;
        // Project a vertical bomb release onto the floor, never a shot from beneath the vault.
        if (includeAirspace && pos.getY() > site.center.getY()) pos = pos.atY(site.center.getY());
        return site.contains(pos) ? site : null;
    }

    boolean contains(BlockPos pos) { return bounds.contains(pos.getCenter()); }

    int floor(BlockPos pos) {
        int height = pos.getY() - center.getY();
        return height < 0 ? -1 : height > UPPER ? 1 : 0;
    }

    // Only run after the chunk is fully accessible. Removing a block entity calls back into the level.
    static void updateBooths(ServerLevel level, LevelChunk chunk) {
        var site = index(level).chunks.get(chunk.getPos().toLong());
        if (site == null) return;
        for (var rotation : Rotation.values()) {
            for (int dx : new int[]{-11, 11}) {
                var chest = site.center.offset(new BlockPos(dx, 1, -10).rotate(rotation));
                if (chunk.getPos().equals(new ChunkPos(chest)) && chunk.getBlockState(chest).is(Blocks.ENDER_CHEST)) {
                    // Exact legacy fixtures only. No drops, player inventory access or general protection bypass.
                    var before = chunk.setBlockState(chest, Blocks.AIR.defaultBlockState(), false);
                    if (before != null) level.sendBlockUpdated(chest, before, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
            updateSign(chunk, site.center.offset(new BlockPos(-5, 2, -16).rotate(rotation)), "安全须知");
            updateSign(chunk, site.center.offset(new BlockPos(5, 2, -16).rotate(rotation)), "严禁施工");
            updateSign(chunk, site.center.offset(new BlockPos(8, 2, -16).rotate(rotation)), "禁止开公箱");
            updateSign(chunk, site.center.offset(new BlockPos(-2, UPPER + 1, 9).rotate(rotation)), "金库专梯");
            updateSign(chunk, site.center.offset(new BlockPos(-2, LOWER + 1, 9).rotate(rotation)), "返回二层");
        }
    }

    private static void updateSign(LevelChunk chunk, BlockPos pos, String oldTitle) {
        if (!chunk.getPos().equals(new ChunkPos(pos))
                || !(chunk.getBlockEntity(pos) instanceof SignBlockEntity sign)) return;
        for (boolean front : new boolean[]{true, false}) {
            var text = front ? sign.getFrontText() : sign.getBackText();
            if (!oldTitle.equals(text.getMessage(0, false).getString())) continue;
            if ("安全须知".equals(oldTitle)) {
                if (!"双手都检查".equals(text.getMessage(2, false).getString())) continue;
                text = text.setMessage(2, Component.literal("射箭开枪即通缉"));
            } else if ("严禁施工".equals(oldTitle)) {
                if (!"禁止倒水倒桶".equals(text.getMessage(2, false).getString())) continue;
                text = text.setMessage(2, Component.literal("禁架枪禁倒桶"));
            } else if ("禁止开公箱".equals(oldTitle)) {
                text = text.setMessage(0, Component.literal("开箱或开电梯").withStyle(net.minecraft.ChatFormatting.BOLD))
                        .setMessage(1, Component.literal("全场通缉四十分钟"))
                        .setMessage(2, Component.literal("守卫分层执勤"));
            } else if ("请勿离开电梯".equals(text.getMessage(3, false).getString())) {
                text = text.setMessage(2, Component.literal("原地等三十秒"))
                        .setMessage(3, Component.literal("启动全场通缉"));
            } else continue;
            sign.setText(text, front);
            sign.setChanged();
        }
    }

    // Inventories live in the server save, never on a block with an automation capability.
    private ExchangeSite(Index index, BlockPos center) {
        this.center = center.immutable();
        bounds = AABB.encapsulatingFullBlocks(center.offset(-RADIUS, -7, -RADIUS), center.offset(RADIUS, 17, RADIUS));
        desk = storage(index);
        vault = storage(index);
    }

    private SimpleContainer storage(Index index) {
        var container = new SimpleContainer(9);
        container.addListener(ignored -> index.setDirty());
        return container;
    }

    static final class Index extends SavedData {
        private final Map<Long, ExchangeSite> sites = new HashMap<>();
        private final Map<Long, ExchangeSite> chunks = new HashMap<>();
        private final Map<ChunkPos, Integer> pendingBooths = new HashMap<>();

        // Load fires before the chunk future completes. Never read or mutate its blocks in that event.
        void scheduleBooths(ChunkPos pos) {
            if (chunks.containsKey(pos.toLong())) pendingBooths.put(pos, 20);
        }

        void finishBooths(ServerLevel level) {
            if (pendingBooths.isEmpty()) return;
            for (var pos : java.util.List.copyOf(pendingBooths.keySet())) {
                var chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
                if (chunk == null && pendingBooths.computeIfPresent(pos, (key, ticks) -> ticks - 1) > 0) continue;
                pendingBooths.remove(pos);
                if (chunk != null) updateBooths(level, chunk);
            }
        }

        private ExchangeSite add(BlockPos pos) {
            var site = new ExchangeSite(this, pos);
            sites.put(pos.asLong(), site);
            ChunkPos.rangeClosed(new ChunkPos(pos.offset(-RADIUS, 0, -RADIUS)),
                    new ChunkPos(pos.offset(RADIUS, 0, RADIUS))).forEach(chunk -> chunks.put(chunk.toLong(), site));
            return site;
        }

        ExchangeSite register(ServerLevel level, BlockPos pos) {
            var existing = sites.get(pos.asLong());
            if (existing != null) return existing;
            var site = add(pos);
            var key = new ItemStack(Exchange.KEY.get());
            CustomData.update(DataComponents.CUSTOM_DATA, key, tag -> tag.putLong("Exchange", pos.asLong()));
            site.desk.setItem(4, key);
            int count = 3 + level.random.nextInt(5);
            for (int i = 0; i < count; i++) {
                var stack = new ItemStack(Items.EMERALD, 64);
                stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.VANISHING_CURSE), 1);
                site.vault.setItem(i, stack);
            }
            setDirty();
            return site;
        }


        private static CompoundTag pack(SimpleContainer box, HolderLookup.Provider provider) {
            var slots = net.minecraft.core.NonNullList.withSize(box.getContainerSize(), ItemStack.EMPTY);
            for (int i = 0; i < slots.size(); i++) slots.set(i, box.getItem(i));
            return net.minecraft.world.ContainerHelper.saveAllItems(new CompoundTag(), slots, provider);
        }

        private static void unpack(CompoundTag tag, String key, SimpleContainer box, HolderLookup.Provider provider) {
            if (!tag.contains(key, Tag.TAG_COMPOUND)) {
                box.fromTag(tag.getList(key, Tag.TAG_COMPOUND), provider);
                // Old SimpleContainer tags compacted sparse slots.
                if (key.equals("Desk") && box.getItem(0).is(Exchange.KEY.get()) && box.getItem(4).isEmpty())
                    box.setItem(4, box.removeItemNoUpdate(0));
                return;
            }
            var slots = net.minecraft.core.NonNullList.withSize(box.getContainerSize(), ItemStack.EMPTY);
            net.minecraft.world.ContainerHelper.loadAllItems(tag.getCompound(key), slots, provider);
            for (int i = 0; i < slots.size(); i++) box.setItem(i, slots.get(i));
        }

        static Index load(CompoundTag data, HolderLookup.Provider provider) {
            var index = new Index();
            var list = data.getList("Sites", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                var tag = list.getCompound(i);
                var site = index.add(BlockPos.of(tag.getLong("Center")));
                site.extraPosts = tag.getInt("ExtraPosts") & ALL_POSTS;
                unpack(tag, "Desk", site.desk, provider);
                unpack(tag, "Vault", site.vault, provider);
            }
            return index;
        }

        @Override public CompoundTag save(CompoundTag data, HolderLookup.Provider provider) {
            var list = new ListTag();
            for (var site : sites.values()) {
                var tag = new CompoundTag();
                tag.putLong("Center", site.center.asLong());
                tag.putInt("ExtraPosts", site.extraPosts);
                tag.put("Desk", pack(site.desk, provider));
                tag.put("Vault", pack(site.vault, provider));
                list.add(tag);
            }
            data.put("Sites", list);
            return data;
        }
    }
}
