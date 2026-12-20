package cn.minerealms.ImmersiveAstra.compat;

import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Examines bytecode without resolving optional Java types or initializing target classes. */
public final class GcyrCompatibility {
    private static Boolean flight, environment, sky, gravity, distributor;
    private static final List<String> failures = new ArrayList<>();
    private static final Set<String> applied = new LinkedHashSet<>();

    private GcyrCompatibility() {}

    public static synchronized boolean present() {
        var mods = FMLLoader.getLoadingModList();
        return mods != null && mods.getModFileById("gcyr") != null;
    }

    private static boolean methods(String target, String... signatures) {
        return modMethods("gcyr", target, signatures);
    }

    public static boolean codecFuelBuilder() {
        return modMethods("gcyr","argent_matter.gcyr.data.recipe.builder.RocketFuelRecipeBuilder",
                "rocketFuel(Lnet/minecraft/world/level/material/Fluid;FI)Largent_matter/gcyr/data/recipe/builder/RocketFuelRecipeBuilder;",
                "save(Ljava/util/function/Consumer;Lnet/minecraft/resources/ResourceLocation;)V");
    }

    private static boolean modMethods(String modId, String target, String... signatures) {
        var mods = FMLLoader.getLoadingModList();
        if (mods == null || mods.getModFileById(modId) == null) return false;
        var file = mods.getModFileById(modId).getFile();
        try (var input = Files.newInputStream(file.findResource(target.replace('.', '/') + ".class"))) {
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (String signature : signatures) {
                if (node.methods.stream().noneMatch(method -> (method.name + method.desc).equals(signature)))
                    throw new IllegalStateException("missing " + signature);
            }
            return true;
        } catch (Exception | LinkageError error) {
            failures.add(target + ": " + error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    public static synchronized boolean flightAvailable() {
        if (!present()) return false;
        if (flight == null) {
            boolean scanner = methods("argent_matter.gcyr.common.machine.multiblock.RocketScannerMachine", "setRocketBuilt(Z)V");
            boolean rocket = methods("argent_matter.gcyr.common.entity.RocketEntity", "startRocket()V", "goToDestination()V");
            flight = scanner && rocket;
        }
        return flight;
    }

    public static synchronized boolean environmentAvailable() {
        if (!present()) return false;
        if (environment == null) {
            String descriptor = "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/server/level/ServerLevel;)V";
            boolean oxygen = methods("argent_matter.gcyr.common.entity.data.EntityOxygenSystem", "oxygenTick" + descriptor);
            boolean temperature = methods("argent_matter.gcyr.common.entity.data.EntityTemperatureSystem", "temperatureTick" + descriptor);
            environment = oxygen && temperature;
        }
        return environment;
    }

    public static synchronized boolean skyAvailable() {
        if (!present()) return false;
        if (sky == null) sky = methods("argent_matter.gcyr.client.dimension.ClientModSkies", "register()V");
        return sky;
    }

    public static synchronized boolean distributorAvailable() {
        if (!present()) return false;
        if (distributor == null) {
            distributor = methods("argent_matter.gcyr.common.entity.data.EntityOxygenSystem",
                    "inDistributorBubble(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Z");
        }
        return distributor;
    }

    public static synchronized boolean allows(String mixin) {
        if (mixin.endsWith("StationRecipeLogicMixin")) {
            return modMethods("gtceu", "com.gregtechceu.gtceu.api.machine.trait.RecipeLogic",
                    "serverTick()V", "setupRecipe(Lcom/gregtechceu/gtceu/api/recipe/GTRecipe;)V");
        }
        if (mixin.endsWith("GcyrOrePropertyMixin")) {
            return methods("argent_matter.gcyr.common.data.material.GCYRMaterials", "modifyMaterials()V");
        }
        if (mixin.endsWith("GtcaFoundationRecipeMixin")) {
            return modMethods("gtca", "net.mordgren.gtca.data.recipe.permachine.SpaceInfrastructureRecipes",
                    "casings(Ljava/util/function/Consumer;)V");
        }
        if (mixin.endsWith("GtcaPropyneRecipeMixin")) {
            return modMethods("gtca", "net.mordgren.gtca.data.recipe.ChemicalRecipes",
                    "mappline(Ljava/util/function/Consumer;)V");
        }
        if (mixin.endsWith("GtnnNaquadahReactorRecipeMixin")) {
            return modMethods("gtnn", "dev.arbor.gtnn.data.recipes.NaquadahReactor",
                    "machine(Ljava/util/function/Consumer;)V");
        }
        if (mixin.endsWith("LunarCraterMixin")) return present();
        if (mixin.endsWith("PollutionLegacyGcyrFuelMixin")) {
            if (!present()) return false;
            var gcyr = FMLLoader.getLoadingModList().getModFileById("gcyr").getFile();
            if (Files.exists(gcyr.findResource("argent_matter/gcyr/common/data/GCYRRecipeTypes.class"))) return false;
            return modMethods("pollution", "meowmel.pollution.loaders.recipes.GCYRRocketFuels",
                    "init(Ljava/util/function/Consumer;)V");
        }
        if (mixin.endsWith("RocketScannerMachineMixin") || mixin.endsWith("RocketEntityLaunchMixin")) return flightAvailable();
        if (mixin.endsWith("CabinOxygenMixin") || mixin.endsWith("CabinTemperatureMixin")) return environmentAvailable();
        if (mixin.endsWith("EarthOrbitSkyMixin") || mixin.endsWith("EarthOrbitEffectsMixin")) return skyAvailable();
        if (mixin.endsWith("RocketGravityMixin")) {
            if (!present()) return false;
            if (gravity == null) gravity = methods("argent_matter.gcyr.common.entity.RocketGravity", "get(Lnet/minecraft/world/level/Level;)D");
            return gravity;
        }
        return false;
    }

    public static synchronized void applied(String name) { applied.add(name.substring(name.lastIndexOf('.') + 1)); }

    public static synchronized String status() {
        return "gcyr present=" + present() + "; preflight flight=" + flight + ",environment=" + environment
                + ",sky=" + sky + ",gravity=" + gravity + "; applied=" + applied + "; failures=" + failures;
    }
}
