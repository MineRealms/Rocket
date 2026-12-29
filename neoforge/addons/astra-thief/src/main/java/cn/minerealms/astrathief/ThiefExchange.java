package cn.minerealms.astrathief;

import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.core.registries.BuiltInRegistries;

/** The exchange build keeps its own persistent site index, including manually placed sites. */
final class ThiefExchange {
    private static final ResourceLocation MARS = ResourceLocation.parse("gcyr:mars");
    private static final ResourceKey<Structure> EXCHANGE = ResourceKey.create(Registries.STRUCTURE,
            ResourceLocation.parse("immersiveastra:interstellar_exchange"));

    // Earlier standalone Mars builds expose the same check without an IMC message.
    private static BiPredicate<ServerLevel, BlockPos> protection = (level, pos) -> SiteIndex.CHECK.test(level, pos);

    private ThiefExchange() {}

    static void connect(BiPredicate<ServerLevel, BlockPos> check) {
        protection = check;
    }

    static boolean protects(ServerLevel level, BlockPos pos) {
        return level.dimension().location().equals(MARS) && protection.test(level, pos);
    }

    private static final class SiteIndex {
        // Resolve once, only on Mars. Astra versions without ExchangeLaw can still use
        // a worldgen structure supplied by a pack. The ice exchange is unrelated.
        static final BiPredicate<ServerLevel, BlockPos> CHECK = bind();

        @SuppressWarnings("unchecked")
        private static BiPredicate<ServerLevel, BlockPos> bind() {
            if (BuiltInRegistries.BLOCK.containsKey(ResourceLocation.parse("immersiveastra:exchange_core"))) {
                try {
                    var law = Class.forName("cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw",
                            false, ThiefExchange.class.getClassLoader());
                    var check = MethodHandles.publicLookup().findStatic(law, "protectedBlock",
                            MethodType.methodType(boolean.class, Level.class, BlockPos.class));
                    return MethodHandleProxies.asInterfaceInstance(BiPredicate.class, check);
                } catch (ReflectiveOperationException | LinkageError ex) {
                    LogUtils.getLogger().warn("Exchange site API unavailable, checking worldgen bounds", ex);
                }
            }
            return (level, pos) -> level.hasChunkAt(pos)
                    && level.structureManager().getStructureWithPieceAt(pos, holder -> holder.is(EXCHANGE)).isValid();
        }
    }
}
