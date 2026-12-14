package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.dimension.PlanetRegistry;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.compat.industry.AstraIndustryRecipes;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.tag.TagPrefix;
import com.gregtechceu.gtceu.data.item.GTItems;
import com.gregtechceu.gtceu.data.material.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.GTRecipeTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;

public final class SurveyTools {
    public static final DeferredItem<Item> CONCENTRATE = Astra.ITEMS.registerSimpleItem("lunar_mineral_concentrate");
    static final DeferredItem<Item> CORE = Astra.ITEMS.registerSimpleItem("sealed_regolith_core");
    static final DeferredItem<Item> CANISTER = Astra.ITEMS.register("survey_canister", Canister::new);
    static final DeferredItem<Item> MANEUVER = Astra.ITEMS.register("eva_maneuver_tool", ManeuverTool::new);
    private static final TagKey<Block> REGOLITH = TagKey.create(Registries.BLOCK, id("surveyable_regolith"));

    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, name); }

    static void init(IEventBus bus) {
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            event.accept(MANEUVER.get());
            if (ModList.get().isLoaded("gcyr")) event.accept(CANISTER.get());
        });
    }

    static void addRecipes(RecipeOutput out) {
        int voltage = GTValues.VA[GTValues.EV];
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("station/maneuver_tool"))
                .inputItems(GTItems.ELECTRIC_PUMP_EV.get()).inputItems(GTItems.BATTERY_HV_LITHIUM.get())
                .inputItems(TagPrefix.plate, GTMaterials.Titanium, 4).outputItems(MANEUVER.get())
                .EUt(voltage).duration(320).save(out);
        if (!ModList.get().isLoaded("gcyr")) return;
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("station/survey_canister"))
                .inputItems(TagPrefix.plate, GTMaterials.Titanium, 4).inputItems(AstraIndustryRecipes.PRESSURE_LAMINATE.get())
                .outputItems(CANISTER.get(), 4).EUt(voltage).duration(260).save(out);
        GTRecipeTypes.CENTRIFUGE_RECIPES.recipeBuilder(id("station/lunar_concentrate"))
                .inputItems(CORE.get()).outputItems(CONCENTRATE.get(), 2).outputItems(CANISTER.get())
                .EUt(voltage).duration(360).save(out);
    }

    private static final class ManeuverTool extends Item {
        ManeuverTool() { super(new Properties().durability(96)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (!PlanetRegistry.zeroGravity(level) || player.isPassenger() || player.isSpectator()
                    || player.getAbilities().flying || player.getCooldowns().isOnCooldown(this))
                return InteractionResultHolder.pass(stack);
            if (!level.isClientSide) {
                if (SpaceRuntime.hasGravityField(player)) return InteractionResultHolder.fail(stack);
                var velocity = player.isShiftKeyDown() ? player.getDeltaMovement().scale(.2)
                        : player.getDeltaMovement().add(player.getLookAngle().scale(.26));
                if (velocity.lengthSqr() > .36) velocity = velocity.normalize().scale(.6);
                player.setDeltaMovement(velocity);
                player.hurtMarked = true;
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                player.getCooldowns().addCooldown(this, 12);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
    }

    private static final class Canister extends Item {
        Canister() { super(new Properties().stacksTo(16)); }

        @Override public InteractionResult useOn(UseOnContext context) {
            var level = context.getLevel();
            var pos = context.getClickedPos();
            var state = level.getBlockState(pos);
            if (!level.dimension().equals(LunarSystems.MOON) || !state.is(REGOLITH)) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            if (!(context.getPlayer() instanceof ServerPlayer player) || player.isSpectator() || player.isPassenger()
                    || !player.mayBuild() || !server.mayInteract(player, pos)) return InteractionResult.FAIL;
            if (server.getEntitiesOfClass(LunarCraftEntity.class, new AABB(pos).inflate(32),
                    craft -> craft.phase() == LunarCraftEntity.Phase.LANDED && player.getUUID().equals(craft.owner())).isEmpty()) {
                player.displayClientMessage(Component.translatable("immersiveastra.station.sample.site"), true);
                return InteractionResult.FAIL;
            }
            if (CommonHooks.fireBlockBreak(server, player.gameMode.getGameModeForPlayer(), player, pos, state).isCanceled()
                    || server.getBlockState(pos) != state || !server.destroyBlock(pos, false, player)) return InteractionResult.FAIL;
            var stack = context.getItemInHand();
            var sample = new ItemStack(CORE.get());
            stack.shrink(1);
            if (stack.isEmpty()) player.setItemInHand(context.getHand(), sample);
            else if (!player.addItem(sample)) player.drop(sample, false);
            return InteractionResult.CONSUME;
        }
    }
}
