package cn.minerealms.astracivilization.bandfolk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbility;

/** A bounded survey at seal time. Never expand the order into adjoining veins or buildings. */
final class GatherPlan {
    static final int MAX_TRUNK = 16;
    private static final TagKey<Block> FORGE_ORES = tag("forge", "ores");
    private static final TagKey<Block> C_ORES = tag("c", "ores");
    private static final TagKey<Block> EXCLUDED = tag("bandfolk", "gathering_excluded");
    private static TagKey<Block> tag(String ns, String path) {
        return BlockTags.create(ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    enum Grade {
        COMMON("common", 40), UNCOMMON("uncommon", 80), RARE("rare", 160), EXCEPTIONAL("exceptional", 320);
        final TagKey<Block> override;
        final int ticks;
        Grade(String name, int ticks) {
            this.override = tag("bandfolk", "mining/" + name);
            this.ticks = ticks;
        }
    }

    private static final Pattern RICHEST = Pattern.compile("(.+_)?(diamond|emerald|netherite|naquadah|naquadria|neutronium|trinium|europium)_ore");
    private static final Pattern RARE = Pattern.compile("(.+_)?(gold|lapis|ruby|sapphire|platinum|iridium|tungsten|uranium|thorium|osmium|monazite|tantalite)_ore");
    private static final Pattern COMMON = Pattern.compile("(.+_)?(coal|copper|tin|lignite|magnetite|hematite|limonite|malachite)_ore");

    static Grade grade(BlockState state) {
        for (Grade g : Grade.values()) if (state.is(g.override)) return g;
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String name = id.getPath();
        if (state.is(Blocks.ANCIENT_DEBRIS)) return Grade.EXCEPTIONAL;
        if (!state.is(FORGE_ORES) && !state.is(C_ORES)
                && !(id.getNamespace().equals("gtceu") && name.endsWith("_ore"))) return null;
        if (RICHEST.matcher(name).matches()) return Grade.EXCEPTIONAL;
        if (RARE.matcher(name).matches()) return Grade.RARE;
        if (COMMON.matcher(name).matches()) return Grade.COMMON;
        return state.is(BlockTags.NEEDS_DIAMOND_TOOL) ? Grade.RARE : Grade.UNCOMMON;
    }

    record Target(BlockPos pos, Block block, int height) {
        boolean accepts(ItemStack tool, boolean mine) {
            if (tool.isEmpty() || !tool.isDamageableItem() || tool.getMaxDamage() - tool.getDamageValue() < height
                    || !tool.canPerformAction(ItemAbility.get(mine ? "pickaxe_dig" : "axe_dig"))) return false;
            var state = block.defaultBlockState();
            return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        }

        int duration(ServerLevel level, ItemStack tool, boolean mine) {
            var state = level.getBlockState(pos);
            var grade = mine ? grade(state) : null;
            int base = grade == null ? 20 : grade.ticks;
            double hardness = Math.max(.5, state.getDestroySpeed(level, pos) / (mine ? 3.0 : 2.0));
            int efficiency = EnchantmentHelper.getItemEnchantmentLevel(
                    level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                            .getOrThrow(Enchantments.EFFICIENCY), tool);
            double speed = tool.getDestroySpeed(state) + (efficiency > 0 ? efficiency * efficiency + 1 : 0);
            return (int)Math.ceil(base * height * hardness * 6 / Math.max(1, Math.min(12, speed)));
        }
    }

    final List<Target> targets;
    final UUID id;
    int worked, duration;
    // The live cursor owns worked. Shelved partial cuts belong only to the
    // original surveyed target, never to the next ore or tree.
    final int[] partial;
    boolean committed;
    long lastSwing = -1;
    String status = "";

    private GatherPlan(UUID id, List<Target> targets) {
        this.id = id;
        this.targets = List.copyOf(targets);
        partial = new int[targets.size()];
    }

    static boolean allowed(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (!HandTerrain.editable(level, pos) || !level.mayInteract(player, pos)) return false;
        var s = level.getBlockState(pos);
        return !s.hasBlockEntity() && !s.is(EXCLUDED) && s.getDestroySpeed(level, pos) >= 0 && s.getFluidState().isEmpty();
    }

    static GatherPlan survey(ServerPlayer player, BlockPos first, BlockPos end, boolean mine) {
        var level = player.serverLevel();
        var list = new ArrayList<Target>();
        BlockPos high = mine ? end : end.atY(Math.max(first.getY(), end.getY()) + 1);
        BlockPos low = mine ? first : first.atY(Math.min(first.getY(), end.getY()));
        for (BlockPos p : BlockPos.betweenClosed(low, high)) {
            if (!level.hasChunkAt(p)) return null;
            var s = level.getBlockState(p);
            if (mine ? grade(s) == null : !s.is(BlockTags.LOGS)) continue;
            int height = mine ? 1 : trunk(level, p, s.getBlock());
            if (height == 0) continue;
            for (int i = 0; i < height; i++) if (!allowed(level, player, p.above(i))) return null;
            list.add(new Target(p.immutable(), s.getBlock(), height));
        }
        // Expose the outside of a seam before trying the ore behind it.
        list.sort(Comparator.comparingDouble(t -> t.pos.distToCenterSqr(player.position())));
        return new GatherPlan(UUID.randomUUID(), list);
    }

    /** Only an upright, unstripped trunk rooted in soil with a natural crown. */
    static int trunk(ServerLevel level, BlockPos root, Block log) {
        if (!level.getBlockState(root.below()).is(BlockTags.DIRT)
                || BuiltInRegistries.BLOCK.getKey(log).getPath().contains("stripped")) return 0;
        int n = 0;
        while (n <= MAX_TRUNK) {
            var state = level.getBlockState(root.above(n));
            if (!state.is(log)) break;
            if (state.hasProperty(RotatedPillarBlock.AXIS) && state.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Y)
                return 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                var side = root.above(n).relative(d);
                if (!level.hasChunkAt(side)) return 0;
                var neighbor = level.getBlockState(side);
                if (neighbor.is(BlockTags.PLANKS) || neighbor.is(BlockTags.WOODEN_STAIRS)
                        || neighbor.is(BlockTags.WOODEN_SLABS) || neighbor.hasBlockEntity()) return 0;
            }
            n++;
        }
        if (n < 3 || n > MAX_TRUNK) return 0;
        var top = root.above(n - 1);
        int leaves = 0;
        for (var d : Direction.values()) {
            var s = level.getBlockState(top.relative(d));
            if (s.is(BlockTags.LEAVES) && !s.getOptionalValue(LeavesBlock.PERSISTENT).orElse(false)) leaves++;
        }
        return leaves >= 2 ? n : 0;
    }

    CompoundTag save() {
        var data = new CompoundTag();
        data.putUUID("Id", id);
        data.putInt("Worked", worked);
        data.putIntArray("Partial",partial.clone());
        data.putBoolean("Committed", committed);
        var entries = new ListTag();
        for (Target t : targets) {
            var e = new CompoundTag();
            e.putLong("Pos", t.pos.asLong());
            e.putString("Block", BuiltInRegistries.BLOCK.getKey(t.block).toString());
            e.putInt("Height", t.height);
            entries.add(e);
        }
        data.put("Targets", entries);
        return data;
    }

    static GatherPlan load(CompoundTag data, BlockPos first, BlockPos end, boolean mine) {
        var entries = data.getList("Targets", Tag.TAG_COMPOUND);
        if (!data.hasUUID("Id") || entries.isEmpty() || entries.size() > 729) return null;
        var targets = new ArrayList<Target>();
        for (int i = 0; i < entries.size(); i++) {
            var e = entries.getCompound(i);
            var pos = BlockPos.of(e.getLong("Pos"));
            var id = ResourceLocation.tryParse(e.getString("Block"));
            int height = e.getInt("Height");
            if (id == null || height < 1 || height > (mine ? 1 : MAX_TRUNK)
                    || !between(pos.getX(), first.getX(), end.getX()) || !between(pos.getZ(), first.getZ(), end.getZ())
                    || pos.getY() < Math.min(first.getY(), end.getY())
                    || pos.getY() > Math.max(first.getY(), end.getY()) + (mine ? 0 : 1)) return null;
            targets.add(new Target(pos, BuiltInRegistries.BLOCK.get(id), height));
        }
        var plan = new GatherPlan(data.getUUID("Id"), targets);
        plan.worked = Math.max(0, data.getInt("Worked"));
        int[] saved = data.getIntArray("Partial");
        if (saved.length == plan.partial.length)
            for (int i=0; i<saved.length; i++) plan.partial[i] = Math.max(0,saved[i]);
        plan.committed = plan.worked > 0 || data.getBoolean("Committed");
        return plan;
    }

    private static boolean between(int value, int a, int b) {
        return value >= Math.min(a,b) && value <= Math.max(a,b);
    }
}
