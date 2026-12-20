package cn.minerealms.armory;

import com.gregtechceu.gtceu.api.GTValues;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;

final class Factory {
    private static final String[] PLATES = {"", "steel", "aluminium", "stainless_steel", "titanium",
            "tungsten_steel", "rhodium_plated_palladium", "naquadah_alloy", "darmstadtium"};
    private static final String[] VOLTAGE = {"", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv"};

    private static Item gt(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("gtceu", id))
                .orElseThrow(() -> new IllegalStateException("Unknown GT item " + id));
    }

    // The loader adapter owns the builder package and output type.
    static void register(ArmoryAddon.Sink save) {
        boolean space = Armory.space();
        int[] circuit = new int[9];
        for (Gear gear : Gear.values()) {
            int tier = gear.tier;
            int slot = ++circuit[tier];
            if (!gear.enabled(space) || (gear == Gear.UV_HELIOSTAT && SolarPlant.replaced())) continue;
            boolean line = tier >= 6;
            var recipe = ArmoryAddon.builder(gear.id(), line)
                    .inputItems(gt(PLATES[tier] + "_plate"), tier + 1)
                    .inputItems(gt(VOLTAGE[tier] + "_sensor"), line ? 2 : 1)
                    .outputItems(Armory.item(gear), gear.kind == Gear.Kind.BURST ? 8 : 1)
                    .duration(60 * tier).EUt(GTValues.VA[tier]);
            if (!line) {
                if (gear == Gear.ARCHIVE_DESK) recipe.circuitMeta(23).inputItems(Items.BOOKSHELF)
                        .inputItems(Items.PAPER, 4).inputItems(Items.GLASS_PANE, 2);
                else if (gear == Gear.SHATTER_CROWN) recipe.circuitMeta(24).inputItems(Items.CALCITE, 4)
                        .inputItems(Items.AMETHYST_SHARD, 3).inputItems(Items.SEA_LANTERN);
                else if (gear == Gear.AURORA_PAD) recipe.circuitMeta(25).inputItems(Items.CHISELED_DEEPSLATE, 4)
                        .inputItems(Items.DAYLIGHT_DETECTOR).inputItems(Items.COPPER_BLOCK, 2);
                else if (gear == Gear.AURORA_MISSILE) recipe.circuitMeta(26).inputItems(Items.BLUE_ICE)
                        .inputItems(Items.AMETHYST_CLUSTER).inputItems(Items.ENDER_PEARL);
                else if (gear == Gear.LASER_CANNON) recipe.circuitMeta(27).inputItems(Armory.item(Gear.PULSE))
                        .inputItems(Items.TINTED_GLASS, 2).inputItems(Items.END_ROD, 4);
                else recipe.circuitMeta(slot);
                if (gear.kind == Gear.Kind.SABER) recipe.inputItems(Items.AMETHYST_SHARD, 4);
            } else {
                Item sample = Armory.item(switch (gear) {
                    case CORONA -> Gear.STELLAR;
                    case LUV_LASER_CANNON -> Gear.LASER_CANNON;
                    case UV_HELIOSTAT -> Gear.HALO;
                    case SPECTRUM -> Gear.PULSE;
                    case ARCHIVE -> Gear.STARFALL;
                    case SUNRISE -> Gear.ARC;
                    case TIDE -> Gear.CORONA;
                    case AURORA -> Gear.SPECTRUM;
                    case TRANQUILITY -> Gear.SUNRISE;
                    case HALO -> Gear.TIDE;
                    case RING -> Gear.AURORA;
                    case JUDGEMENT -> Gear.TRANQUILITY;
                    default -> throw new IllegalStateException(gear.id());
                });
                recipe.inputItems(sample).inputItems(gt(VOLTAGE[tier] + "_emitter"), 2);
                if (gear == Gear.UV_HELIOSTAT) recipe.inputItems(gt("high_power_casing"),4)
                        .inputItems(gt("uv_field_generator")).inputItems(gt("uv_electric_motor"),4)
                        .inputItems(gt("uv_electric_pump"),2).duration(2400);
                if (tier == 6) recipe.scannerResearch(r -> r.researchStack(new ItemStack(sample))
                        .researchId("mrarmory/" + gear.id()).duration(1200).EUt(GTValues.VA[4]));
                else recipe.stationResearch(r -> r.researchStack(new ItemStack(sample))
                        .researchId("mrarmory/" + gear.id()).CWUt(tier == 7 ? 16 : 32).EUt(GTValues.VA[tier - 1]));
            }
            save.accept(recipe);
        }
        if (Platform.loaded("pollution")) BuiltInRegistries.ITEM
                .getOptional(ResourceLocation.parse("pollution:astral_lens_basic")).ifPresent(lens ->
                        save.accept(ArmoryAddon.builder("astral_phase", false).circuitMeta(22)
                                .inputItems(lens).inputItems(Armory.item(Gear.ECHO), 4)
                                .outputItems(Armory.item(Gear.PHASE), 12).EUt(GTValues.VA[5]).duration(300)));
    }

    private Factory() {}
}
