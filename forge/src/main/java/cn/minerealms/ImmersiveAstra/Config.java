package cn.minerealms.ImmersiveAstra;

import net.minecraft.resources.ResourceLocation;
import cn.minerealms.ImmersiveAstra.flight.AscentProfile;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Mod.EventBusSubscriber(modid = IA.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public class Config
{
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    private static final ForgeConfigSpec.DoubleValue FLIGHT_TRANSITION_ALTITUDE = BUILDER
            .comment("Overworld flight boundary to space Y=64. Atmosphere uses the same server-synced height.")
            .defineInRange("flightTransitionAltitude", AscentProfile.DEFAULT_TRANSITION_ALTITUDE, 384.0, 16384.0);

    private static final ForgeConfigSpec.BooleanValue ROCKET_SPACE_FLIGHT = BUILDER
            .comment("Allow registered crewed spacecraft with an authorized pilot to cross the space boundary.")
            .define("rocketSpaceFlight", true);

    private static final ForgeConfigSpec.BooleanValue DEBUG_ELYTRA_SPACE_FLIGHT = BUILDER
            .comment("Development only: allow unmounted Elytra gliding through the Overworld/space boundary.",
                    "False denies unmounted ascent; registered spacecraft and safe return remain available.")
            .define("debugElytraSpaceFlight", true);

    private static final ForgeConfigSpec.BooleanValue GENERATE_ORBITAL_TERRAIN = BUILDER
            .comment("Enable the orbital terrain atlas. Reads loaded chunks and estimates distant terrain without generating chunks.",
                    "Older versions could add about 16 GiB of Overworld region files per atlas. Existing regions are not deleted.")
            .define("generateOrbitalTerrain", true);

    // a list of strings that are treated as resource locations for items
    private static final ForgeConfigSpec.ConfigValue<List<? extends String>> ITEM_STRINGS = BUILDER
            .comment("A list of items to log on common setup.")
            .defineListAllowEmpty("items", List.of("minecraft:iron_ingot"), Config::validateItemName);

    static final ForgeConfigSpec SPEC = BUILDER.build();

    public static volatile double flightTransitionAltitude = AscentProfile.DEFAULT_TRANSITION_ALTITUDE;
    public static volatile boolean rocketSpaceFlight = true;
    public static volatile boolean debugElytraSpaceFlight = true;
    public static volatile boolean generateOrbitalTerrain = true;
    public static Set<Item> items = Set.of();
    public static volatile long loadRevision;

    private static boolean validateItemName(final Object obj)
    {
        if (!(obj instanceof String itemName)) return false;
        ResourceLocation id = ResourceLocation.tryParse(itemName);
        return id != null && ForgeRegistries.ITEMS.containsKey(id) && ForgeRegistries.ITEMS.getValue(id) != null;
    }

    @SubscribeEvent
    static void onLoad(final ModConfigEvent event)
    {
        if (event.getConfig().getSpec() != SPEC || event instanceof ModConfigEvent.Unloading) return;
        flightTransitionAltitude = FLIGHT_TRANSITION_ALTITUDE.get();
        rocketSpaceFlight = ROCKET_SPACE_FLIGHT.get();
        debugElytraSpaceFlight = DEBUG_ELYTRA_SPACE_FLIGHT.get();
        generateOrbitalTerrain = GENERATE_ORBITAL_TERRAIN.get();

        // convert the list of strings into a set of items
        items = ITEM_STRINGS.get().stream()
                .map(ResourceLocation::tryParse)
                .filter(Objects::nonNull)
                .map(ForgeRegistries.ITEMS::getValue)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        loadRevision++;
    }
}
