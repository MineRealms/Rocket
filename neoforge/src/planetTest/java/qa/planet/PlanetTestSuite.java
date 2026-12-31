package qa.planet;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.fml.ModList;
import org.slf4j.LoggerFactory;

@GameTestHolder("iaplanet")
public final class PlanetTestSuite {
    private static final String PREFIX = "cn.minerealms.ImmersiveAstra.frontier.";
    private static final List<String> SUITES = List.of(
            "proxima.ProximaGameTests", "proxima.ProximaColonyTests", "europa.EuropaGameTests",
            "exchange.ExchangeGameTests", "raid.RaiderGameTests", "raid.PursuitGameTests",
            "vehicle.AircraftGameTests", "vehicle.ArmoredVehicleTests");

    private PlanetTestSuite() {}

    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        var tests = new ArrayList<TestFunction>();
        try {
            var suites = new ArrayList<>(SUITES.stream().map(suite -> PREFIX + suite).toList());
            if (ModList.get().isLoaded("bandfolk"))
                suites.add("cn.minerealms.astracivilization.bandfolk.RebelGameTests");
            if (ModList.get().isLoaded("astrathief"))
                suites.add("cn.minerealms.astrathief.ThiefGameTests");
            for (var suite : suites) {
                var type = Class.forName(suite);
                var methods = new ArrayList<>(List.of(type.getDeclaredMethods()));
                methods.sort(Comparator.comparing(java.lang.reflect.Method::getName));
                for (var method : methods) {
                    var specification = method.getAnnotation(GameTest.class);
                    if (specification == null) continue;
                    if (type.getSimpleName().equals("ThiefGameTests")
                            && !method.getName().equals("offworldThievesWearTheCorrectSuitsAndKeepThiefRules")) continue;
                    if (specification.template().isEmpty())
                        throw new IllegalStateException("Planet QA requires an explicit template: " + method);
                    var name = (type.getSimpleName() + "." + method.getName()).toLowerCase(Locale.ROOT);
                    var rotation = Rotation.values()[Math.floorMod(specification.rotationSteps(), 4)];
                    var namespace = specification.templateNamespace().isEmpty()
                            ? type.getAnnotation(GameTestHolder.class).value() : specification.templateNamespace();
                    tests.add(new TestFunction("iaplanet_" + specification.batch(), name,
                            "iaplanet:" + namespace + "/" + specification.template(), rotation, specification.timeoutTicks(),
                            specification.setupTicks(), specification.required(), specification.manualOnly(),
                            specification.requiredSuccesses(), specification.attempts(), specification.skyAccess(),
                            helper -> invoke(method, helper)));
                }
            }
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("The IA jar does not contain the planetary regression suites", failure);
        }
        if (tests.isEmpty()) throw new IllegalStateException("No planetary tests were registered");
        LoggerFactory.getLogger(PlanetTestSuite.class).info("PLANET_QA_REGISTERED={}", tests.size());
        return List.copyOf(tests);
    }

    private static void invoke(java.lang.reflect.Method method, GameTestHelper helper) {
        try {
            method.invoke(null, helper);
        } catch (InvocationTargetException failure) {
            var cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("Planetary test failed: " + method, cause);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Planetary test is not public: " + method, failure);
        }
    }
}
