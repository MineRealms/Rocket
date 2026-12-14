package cn.minerealms.ImmersiveAstra.crew;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.hv.FlightRocket;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.propulsion.Propulsion;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.common.recipe.builder.GTRecipeBuilder;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.UUID;

public final class CrewSystems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Astra.MOD_ID);
    public static final DeferredItem<Item> LIFE_SUPPORT = ITEMS.register("hv_life_support",
            () -> new Item(new Item.Properties().stacksTo(16)) {
                @Override
                public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
                    var stack = player.getItemInHand(hand);
                    if (!(player.getVehicle() instanceof FlightRocket rocket) || !rocket.isCrewed()) {
                        return InteractionResultHolder.pass(stack);
                    }
                    if (player instanceof ServerPlayer pilot) {
                        var cabin = pilot.getPersistentData().getCompound(CABIN);
                        if (!matches(cabin, rocket)) return InteractionResultHolder.fail(stack);
                        long now = pilot.server.overworld().getGameTime();
                        long remaining = Math.max(0L, cabin.getLong("Expires") - now);
                        if (remaining <= 1200) {
                            stack.shrink(1);
                            cabin.putLong("Expires", now + remaining + CABIN_TICKS);
                            remaining += CABIN_TICKS;
                        }
                        pilot.displayClientMessage(Component.translatable("astra.crew.remaining", (remaining + 19) / 20), true);
                    }
                    return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
                }

                @Override
                public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> text, TooltipFlag flag) {
                    text.add(Component.translatable("astra.crew.life_support"));
                }
            });
    public static final DeferredItem<Item> VACUUM_CERTIFICATE =
            ITEMS.register("hv_vacuum_certificate", () -> new Certificate(false));
    public static final DeferredItem<Item> CREW_CERTIFICATE =
            ITEMS.register("hv_crew_certificate", () -> new Certificate(true));

    private static final String ORBIT = "immersiveastra:orbital";
    private static final String VACUUM = "immersiveastra:vacuum_proof";
    private static final String TEST = "immersiveastra:c20_uncrewed";
    private static final String CREW = "immersiveastra:crew_proof";
    private static final String CABIN = "immersiveastra:cabin";
    private static final int CABIN_TICKS = 3600 * 20;

    private CrewSystems() {}

    public static void init(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(LIFE_SUPPORT.get());
                event.accept(VACUUM_CERTIFICATE.get());
                event.accept(CREW_CERTIFICATE.get());
            }
        });
    }

    public static void addRecipes(RecipeOutput output) {
        int hv = GTValues.VA[GTValues.HV];
        assembler("hv_life_support")
                .inputItems(Propulsion.TANK_PANEL.get(), 4)
                .inputItems(Propulsion.SEAL.get(), 4)
                .inputItems(Propulsion.PV_CELL.get(), 2)
                .inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(TagPrefix.dust, GTMaterials.Redstone, 2)
                .inputItems(new ItemStack(Items.GLASS))
                .inputItems(TagPrefix.dust, GTMaterials.SodiumHydroxide, 2)
                .inputFluids(GTMaterials.Oxygen.getFluid(1000))
                .outputItems(LIFE_SUPPORT.get()).EUt(hv).duration(650).save(output);

        // The portable flight path has no ground test stand. Preserve the original 600 x 2 mB oxygen test.
        assembler("hv_vacuum_certificate")
                .inputItems(LIFE_SUPPORT.get())
                .inputItems(Propulsion.SEAL.get(), 4)
                .notConsumable(Propulsion.ORBITAL_DATA.get())
                .inputFluids(GTMaterials.Oxygen.getFluid(1200))
                .outputItems(VACUUM_CERTIFICATE.get()).EUt(hv).duration(600).save(output);

        // A blank card alone never grants flight clearance. Its holder must have a personal recovery record.
        assembler("hv_crew_certificate")
                .inputItems(new ItemStack(Items.PAPER))
                .notConsumable(Propulsion.ORBITAL_DATA.get())
                .circuitMeta(23)
                .outputItems(CREW_CERTIFICATE.get()).EUt(hv).duration(200).save(output);
    }

    private static GTRecipeBuilder assembler(String id) {
        return GTRecipeBuilder.of(ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, id), GTRecipeTypes.ASSEMBLER_RECIPES);
    }

    private static CompoundTag progress(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static boolean deny(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("astra.crew." + key), true);
        return false;
    }

    public static boolean vacuumReady(ServerPlayer player) {
        var data = progress(player);
        if (!data.getBoolean(ORBIT)) return deny(player, "need_orbit");
        if (!data.hasUUID(VACUUM)) return deny(player, "need_vacuum");
        return true;
    }

    /** Only called from the owner-checked, landed and recovered uncrewed orbital mission. */
    public static void recordUncrewedReturn(ServerPlayer owner) {
        if (owner.serverLevel().dimension() != Level.OVERWORLD || !vacuumReady(owner)) return;
        var data = progress(owner);
        if (data.getBoolean(TEST)) return;
        data.putBoolean(TEST, true);
        owner.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
        owner.sendSystemMessage(Component.translatable("astra.crew.returned"));
    }

    public static boolean qualified(ServerPlayer player) {
        if (!vacuumReady(player)) return false;
        var data = progress(player);
        if (!data.getBoolean(TEST)) return deny(player, "need_test");
        if (!data.hasUUID(CREW)) return deny(player, "need_crew");
        return true;
    }

    public static boolean ready(ServerPlayer player) {
        if (!qualified(player)) return false;
        if (supply(player).isEmpty()) return deny(player, "need_supply");
        return true;
    }

    public static boolean passengerReady(ServerPlayer player) {
        return vacuumReady(player) && (!supply(player).isEmpty() || deny(player, "need_supply"));
    }

    private static ItemStack supply(ServerPlayer player) {
        for (var stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.is(LIFE_SUPPORT.get())) return stack;
        }
        var offhand = player.getOffhandItem();
        return offhand.is(LIFE_SUPPORT.get()) ? offhand : ItemStack.EMPTY;
    }

    /** Called after mounting. Bind one supply to this vehicle only, across dimension changes. */
    public static void consume(ServerPlayer player) {
        if (!(player.getVehicle() instanceof FlightRocket rocket) || rocket.vehicle() != HvVehicle.C20) return;
        var data = player.getPersistentData();
        var cabin = data.getCompound(CABIN);
        if (matches(cabin, rocket) && cabin.getLong("Expires") > player.server.overworld().getGameTime()) return;
        if (!(player.getUUID().equals(rocket.owner()) ? ready(player) : passengerReady(player))) return;
        supply(player).shrink(1);
        player.getInventory().setChanged();
        cabin.putUUID("Vehicle", rocket.getUUID());
        cabin.putLong("Expires", player.server.overworld().getGameTime() + CABIN_TICKS);
        data.put(CABIN, cabin);
    }

    private static boolean matches(CompoundTag cabin, FlightRocket rocket) {
        return cabin.hasUUID("Vehicle") && cabin.getUUID("Vehicle").equals(rocket.getUUID());
    }

    public static boolean supplied(ServerPlayer player) {
        if (!(player.getVehicle() instanceof FlightRocket rocket) || rocket.vehicle() != HvVehicle.C20
                || !rocket.isCrewed() || rocket.isRemoved() || !player.isAlive()) return false;
        var cabin = player.getPersistentData().getCompound(CABIN);
        return matches(cabin, rocket) && player.server.overworld().getGameTime() < cabin.getLong("Expires");
    }

    public static void protect(ServerPlayer player) {
        if (!supplied(player)) return;
        player.setAirSupply(player.getMaxAirSupply());
        long remaining = player.getPersistentData().getCompound(CABIN).getLong("Expires")
                - player.server.overworld().getGameTime();
        if (remaining == 1200 || remaining == 600 || remaining == 200) {
            player.sendSystemMessage(Component.translatable("astra.crew.warning", remaining / 20));
        }
    }

    private static final class Certificate extends Item {
        private final boolean crew;

        private Certificate(boolean crew) {
            super(new Properties().stacksTo(1));
            this.crew = crew;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer owner && !sign(owner, stack)) return InteractionResultHolder.fail(stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        private boolean sign(ServerPlayer player, ItemStack stack) {
            if (player.serverLevel().dimension() != Level.OVERWORLD) return deny(player, "earth_only");
            var data = progress(player);
            if (!data.getBoolean(ORBIT)) return deny(player, "need_orbit");
            if (crew && !vacuumReady(player)) return false;
            if (crew && !data.getBoolean(TEST)) return deny(player, "need_test");
            var proof = crew ? CREW : VACUUM;
            var custom = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (custom.contains("AstraOwner") || custom.contains("AstraProof")) {
                if (!custom.hasUUID("AstraOwner") || !player.getUUID().equals(custom.getUUID("AstraOwner"))
                        || !custom.hasUUID("AstraProof") || !data.hasUUID(proof)
                        || !data.getUUID(proof).equals(custom.getUUID("AstraProof"))) return deny(player, "invalid");
            } else {
                if (!data.hasUUID(proof)) data.putUUID(proof, UUID.randomUUID());
                custom.putUUID("AstraOwner", player.getUUID());
                custom.putUUID("AstraProof", data.getUUID(proof));
                custom.putString("AstraPilot", player.getGameProfile().getName());
                stack.set(DataComponents.CUSTOM_DATA, CustomData.of(custom));
                player.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
            }
            player.sendSystemMessage(Component.translatable(crew ? "astra.crew.qualified" : "astra.crew.vacuum"));
            return true;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> text, TooltipFlag flag) {
            var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (tag.hasUUID("AstraOwner")) text.add(Component.translatable("astra.crew.holder", tag.getString("AstraPilot")));
            else text.add(Component.translatable(crew ? "astra.crew.sign_crew" : "astra.crew.sign_vacuum"));
        }
    }
}
