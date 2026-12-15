package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.function.Supplier;

public final class StationEquipment {
    public static final RegistryObject<Block> RADIATOR = block("station_radiator", Radiator::new);
    public static final RegistryObject<Block> POWER_COUPLER = block("station_power_coupler", () -> new Block(metal()));
    public static final RegistryObject<Block> FIELD_PANEL = block("gravity_adjustment_module", StationGravity.Panel::new);
    public static final RegistryObject<Block> OBSERVATORY = block("orbital_observatory", () -> new StationScience.Instrument(true));
    public static final RegistryObject<Block> ESSENTIA_LAB = block("orbital_essentia_lab", () -> new StationScience.Instrument(false));
    public static final RegistryObject<Item> RADIATOR_ITEM = item(RADIATOR);
    public static final RegistryObject<Item> POWER_COUPLER_ITEM = item(POWER_COUPLER);
    public static final RegistryObject<Item> FIELD_PANEL_ITEM = item(FIELD_PANEL);
    public static final RegistryObject<Item> OBSERVATORY_ITEM = item(OBSERVATORY);
    public static final RegistryObject<Item> ESSENTIA_LAB_ITEM = item(ESSENTIA_LAB);
    public static final RegistryObject<Item> UPPER_DECK = part("upper_deck_kit");
    public static final RegistryObject<Item> LOWER_DECK = part("lower_deck_kit");
    public static final RegistryObject<Item> DEPLOYMENT_CORE = IA.ITEMS.register(StationMaterials.CORE,
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final RegistryObject<Item> STRUCTURAL_PACK = part(StationMaterials.STRUCTURAL_PACK);
    public static final RegistryObject<Item> PRECISION_FEED = part(StationMaterials.PRECISION_FEED);
    public static final RegistryObject<Item> LAMINATED_MATRIX = part(StationMaterials.LAMINATED_MATRIX);
    public static final RegistryObject<Item> NODE_KIT = IA.ITEMS.register("station_node_kit",
            () -> new StationAnnex.Kit(StationAnnex.Kind.NODE));
    public static final RegistryObject<Item> CARGO_KIT = IA.ITEMS.register("station_cargo_kit",
            () -> new StationAnnex.Kit(StationAnnex.Kind.CARGO));
    public static final RegistryObject<Item> SAMPLE_CANISTER = IA.ITEMS.register("survey_canister", StationScience.Canister::new);
    public static final RegistryObject<Item> LUNAR_CORE = part("sealed_regolith_core");
    public static final RegistryObject<Item> CONCENTRATE = part("lunar_mineral_concentrate");
    public static final RegistryObject<Item> ORBITAL_ALLOY = part("orbital_refined_alloy");
    public static final RegistryObject<Item> VACUUM_BLANK = part("vacuum_brazed_blank");
    public static final RegistryObject<Item> BERTH_GUIDE = IA.ITEMS.register("orbital_berth_guide", StationScience.BerthGuide::new);
    public static final RegistryObject<Item> STAR_CELL = IA.ITEMS.register("orbital_star_cell", StationScience.StarCell::new);
    public static final RegistryObject<Item> ESSENTIA_FLASK = IA.ITEMS.register("condensed_astral_essentia", StationScience.PhaseFlask::new);
    public static final RegistryObject<Item> DIAGNOSTIC = IA.ITEMS.register("station_diagnostic", Diagnostic::new);
    public static final RegistryObject<Item> EVA_THRUSTER = IA.ITEMS.register("eva_maneuver_tool", ManeuverTool::new);

    private StationEquipment() {}

    static final RegistryObject<Block> RIB_T = IA.BLOCKS.register("cabin_frame_t", () -> new CabinFrame('t'));
    static final RegistryObject<Block> RIB_U = IA.BLOCKS.register("cabin_frame_u", () -> new CabinFrame('u'));
    static final RegistryObject<Block> RIB_V = IA.BLOCKS.register("cabin_frame_v", () -> new CabinFrame('v'));
    static final RegistryObject<Block> MANIPULATOR = IA.BLOCKS.register("cabin_manipulator", CabinArm::new);
    public static void init() {}

    public static List<RegistryObject<Item>> hardware() {
        return List.of(RADIATOR_ITEM, POWER_COUPLER_ITEM, FIELD_PANEL_ITEM, UPPER_DECK, LOWER_DECK,
                NODE_KIT, CARGO_KIT, SAMPLE_CANISTER, LUNAR_CORE, CONCENTRATE, ORBITAL_ALLOY,
                VACUUM_BLANK, BERTH_GUIDE, DIAGNOSTIC, EVA_THRUSTER);
    }

    static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().strength(4, 10).requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    private static RegistryObject<Block> block(String name, Supplier<Block> factory) {
        return IA.BLOCKS.register(name, factory);
    }

    private static RegistryObject<Item> item(RegistryObject<Block> block) {
        return IA.ITEMS.register(block.getId().getPath(), () -> new BlockItem(block.get(), new Item.Properties()));
    }

    private static RegistryObject<Item> part(String name) {
        return IA.ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    private static final class Radiator extends Block {
        private static final VoxelShape PROFILE = box(0, 5, 0, 16, 10, 16);

        Radiator() { super(metal().noOcclusion()); }

        @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return PROFILE;
        }
    }

    public static final RegistryObject<Item> CABIN_CORE = IA.ITEMS.register("cabin_core", CabinCore::new);

    private static final class Diagnostic extends Item {
        Diagnostic() { super(new Properties().stacksTo(1)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer serverPlayer) {
                if (player.isShiftKeyDown()) {
                    CabinPlatform.open(serverPlayer);
                    return InteractionResultHolder.consume(player.getItemInHand(hand));
                }
                var station = StationService.current(serverPlayer);
                if (station == null || !station.accessible(player.getUUID())) {
                    return InteractionResultHolder.fail(player.getItemInHand(hand));
                }
                var breathable = StationPressure.habitable(serverPlayer.serverLevel(), station, player.getEyePosition());
                player.displayClientMessage(Component.translatable("immersiveastra.station.diagnostic",
                        Component.translatable(breathable ? "immersiveastra.station.pressurized" : "immersiveastra.station.vacuum"),
                        (long) station.energy, station.industrialHeat, StationUtilities.HEAT_LIMIT,
                        StationGravity.scale(player)), true);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

    private static final class ManeuverTool extends Item {
        ManeuverTool() { super(new Properties().durability(96)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (!PlanetRegistry.zeroGravity(level) || player.isPassenger() || player.isSpectator()
                    || player.getAbilities().flying || player.getCooldowns().isOnCooldown(this)) {
                return InteractionResultHolder.pass(stack);
            }
            if (!level.isClientSide) {
                var velocity = player.isShiftKeyDown() ? player.getDeltaMovement().scale(.2)
                        : player.getDeltaMovement().add(player.getLookAngle().scale(.26));
                if (velocity.lengthSqr() > .36) velocity = velocity.normalize().scale(.6);
                player.setDeltaMovement(velocity);
                player.hurtMarked = true;
                stack.hurtAndBreak(1, player, user -> user.broadcastBreakEvent(hand));
                player.getCooldowns().addCooldown(this, 12);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }
}
