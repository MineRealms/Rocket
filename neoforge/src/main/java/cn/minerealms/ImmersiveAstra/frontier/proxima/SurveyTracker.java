package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.Astra;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

@EventBusSubscriber(modid = Astra.MOD_ID)
final class SurveyTracker extends Item {
    private static final String DESTINATION = "ProximaTrackerDestination";
    private static final String DIMENSION = "ProximaTrackerDimension";
    private static final TagKey<Structure> SITES = TagKey.create(Registries.STRUCTURE, ProximaFrontier.id("survey_sites"));
    private static final ArrayDeque<OreScan> SCANS = new ArrayDeque<>();
    private static final String[] DIRECTIONS = {"south", "southwest", "west", "northwest", "north", "northeast", "east", "southeast"};

    SurveyTracker() { super(new Properties().stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var tracker = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(tracker);
        if (player instanceof ServerPlayer operator) {
            var offhand = player.getOffhandItem();
            var ore = oreSample(offhand);
            if (!offhand.isEmpty() && ore == null) {
                player.displayClientMessage(Component.translatable("proxima.immersiveastra.invalid_sample"), true);
                return InteractionResultHolder.fail(tracker);
            }
            player.getCooldowns().addCooldown(this, 100);
            if (ore == null) surveyStructure(operator, tracker);
            else {
                SCANS.removeIf(scan -> scan.operator == operator);
                SCANS.addLast(new OreScan(operator, tracker, ore));
                player.displayClientMessage(Component.translatable("proxima.immersiveastra.scanning"), true);
            }
        }
        return InteractionResultHolder.sidedSuccess(tracker, level.isClientSide);
    }

    private static Predicate<BlockState> oreSample(ItemStack sample) {
        if (sample.getItem() instanceof BlockItem block && block.getBlock().defaultBlockState().is(Tags.Blocks.ORES)) {
            var state = block.getBlock().defaultBlockState();
            var ore = state.getTags().filter(tag -> tag.location().getNamespace().equals("c")
                    && tag.location().getPath().startsWith("ores/")).findFirst().orElse(null);
            return ore == null ? candidate -> candidate.is(block.getBlock()) : candidate -> candidate.is(ore);
        }
        return sample.getTags().map(TagKey::location).filter(id -> id.getNamespace().equals("c"))
                .filter(id -> id.getPath().startsWith("raw_materials/") || id.getPath().startsWith("gems/"))
                .findFirst().<Predicate<BlockState>>map(id -> {
                    var ore = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c",
                            "ores/" + id.getPath().substring(id.getPath().indexOf('/') + 1)));
                    return state -> state.is(ore);
                }).orElse(null);
    }

    private static void surveyStructure(ServerPlayer player, ItemStack tracker) {
        var level = player.serverLevel();
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        HolderSet<Structure> targets = registry.getTag(SITES).orElse(null);
        if (tracker.has(DataComponents.CUSTOM_NAME)) {
            var selected = ResourceLocation.tryParse(tracker.getHoverName().getString().strip());
            var holder = selected == null ? null : registry.getHolder(ResourceKey.create(Registries.STRUCTURE, selected)).orElse(null);
            if (holder == null) {
                player.displayClientMessage(Component.translatable("proxima.immersiveastra.invalid_site"), true);
                return;
            }
            targets = HolderSet.direct(holder);
        }
        // The generator itself ignores this setting and would sample every candidate for nothing.
        boolean generated = level.getServer().getWorldData().worldGenOptions().generateStructures();
        var match = targets == null || !generated ? null : level.getChunkSource().getGenerator()
                .findNearestMapStructure(level, targets, player.blockPosition(), 6, false);
        if (match == null) {
            player.displayClientMessage(Component.translatable("proxima.immersiveastra.no_site"), true);
            return;
        }
        remember(player, tracker, match.getFirst());
    }

    private static void remember(ServerPlayer player, ItemStack tracker, BlockPos target) {
        CustomData.update(DataComponents.CUSTOM_DATA, tracker, tag -> {
            tag.putLong(DESTINATION, target.asLong());
            tag.putString(DIMENSION, player.level().dimension().location().toString());
        });
        player.displayClientMessage(Component.translatable("proxima.immersiveastra.target", target.getX(), target.getY(), target.getZ()), false);
    }

    @Override public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!selected || !(entity instanceof ServerPlayer player) || player.tickCount % 20 != 0) return;
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.contains(DESTINATION) || !level.dimension().location().toString().equals(tag.getString(DIMENSION))) return;
        var target = BlockPos.of(tag.getLong(DESTINATION));
        double dx = target.getX() + .5 - player.getX(), dz = target.getZ() + .5 - player.getZ();
        int direction = Mth.positiveModulo(Mth.floor(Math.atan2(-dx, dz) * 4 / Math.PI + .5), DIRECTIONS.length);
        int distance = Mth.ceil(Math.hypot(dx, dz));
        player.displayClientMessage(Component.translatable("proxima.immersiveastra.bearing",
                Component.translatable("proxima.immersiveastra.direction." + DIRECTIONS[direction]), distance, target.getY()), true);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("proxima.immersiveastra.tracker_hint"));
        lines.add(Component.translatable("proxima.immersiveastra.ore_hint"));
    }

    @SubscribeEvent public static void scan(ServerTickEvent.Post event) {
        for (int i = 0; i < 8 && !SCANS.isEmpty(); i++) {
            var scan = SCANS.removeFirst();
            if (scan.valid() && !scan.step()) SCANS.addLast(scan);
        }
    }

    @SubscribeEvent public static void discardScans(ServerStoppedEvent event) { SCANS.clear(); }

    private record Section(BlockPos corner, LevelChunkSection blocks) {}

    private static final class OreScan {
        final ServerPlayer operator;
        final ServerLevel level;
        final ItemStack tracker;
        final BlockPos origin;
        final Predicate<BlockState> ore;
        final ArrayDeque<Section> sections;
        BlockPos nearest;
        double distance = Double.MAX_VALUE;

        OreScan(ServerPlayer operator, ItemStack tracker, Predicate<BlockState> ore) {
            this.operator = operator;
            this.level = operator.serverLevel();
            this.tracker = tracker;
            this.ore = ore;
            origin = operator.blockPosition();
            int cx = SectionPos.blockToSectionCoord(origin.getX());
            int cy = SectionPos.blockToSectionCoord(origin.getY());
            int cz = SectionPos.blockToSectionCoord(origin.getZ());
            var nearby = new ArrayList<Section>();
            for (int x = cx - 1; x <= cx + 1; x++) {
                for (int z = cz - 1; z <= cz + 1; z++) {
                    var chunk = level.getChunkSource().getChunkNow(x, z);
                    if (chunk == null) continue;
                    for (int y = Math.max(cy - 3, level.getMinSection()); y < Math.min(cy + 4, level.getMaxSection()); y++) {
                        var corner = new BlockPos(SectionPos.sectionToBlockCoord(x), SectionPos.sectionToBlockCoord(y),
                                SectionPos.sectionToBlockCoord(z));
                        nearby.add(new Section(corner, chunk.getSection(chunk.getSectionIndex(corner.getY()))));
                    }
                }
            }
            nearby.sort(Comparator.comparingDouble(section -> section.corner.offset(8, 8, 8).distSqr(origin)));
            sections = new ArrayDeque<>(nearby);
        }

        boolean valid() {
            return !operator.isRemoved() && operator.isAlive() && operator.level() == level
                    && operator.getMainHandItem() == tracker;
        }

        boolean step() {
            var next = sections.pollFirst();
            if (next != null && level.hasChunkAt(next.corner) && next.blocks.maybeHas(ore)) {
                var cursor = new BlockPos.MutableBlockPos();
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        for (int z = 0; z < 16; z++) {
                            if (!ore.test(next.blocks.getBlockState(x, y, z))) continue;
                            cursor.setWithOffset(next.corner, x, y, z);
                            double candidate = cursor.distSqr(origin);
                            if (candidate >= distance) continue;
                            distance = candidate;
                            nearest = cursor.immutable();
                        }
                    }
                }
            }
            if (!sections.isEmpty()) return false;
            if (nearest == null) operator.displayClientMessage(Component.translatable("proxima.immersiveastra.no_ore"), true);
            else remember(operator, tracker, nearest);
            return true;
        }
    }
}
