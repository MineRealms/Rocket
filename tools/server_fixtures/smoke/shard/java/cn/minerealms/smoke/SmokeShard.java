package cn.minerealms.smoke;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestBatch;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.gametest.GameTestHolder;
import org.objectweb.asm.Type;

/** Registers one share of the GameTests, so several servers can split a suite. Used by gametest.py.
 * A batch is never divided between servers, and every share keeps all batch setup and teardown methods.
 * Vanilla leaves every finished test loaded and ticking. Late tests then run on an overloaded server, where residents
 * put off their work and miss the time limit, so each batch is cleared away before the next one starts, and starts
 * only when its own chunks are ready, always in the morning. */
@Mod("ia_smoke_shard")
public final class SmokeShard {
    private static final Type HOLDER = Type.getType(GameTestHolder.class);
    private static final int TOGETHER = 16;

    public SmokeShard() {
        FMLJavaModLoadingContext.get().getModEventBus().addListener(SmokeShard::share);
        MinecraftForge.EVENT_BUS.addListener(SmokeShard::isolate);
    }

    private static void isolate(ServerStartingEvent event) {
        if (!(event.getServer() instanceof GameTestServer server)) return;
        try {
            var field = GameTestServer.class.getDeclaredField("testBatches");
            field.setAccessible(true);
            @SuppressWarnings("unchecked") var batches = (List<GameTestBatch>) field.get(server);
            var smaller = new ArrayList<GameTestBatch>();
            for (var batch : batches) {
                var tests = new ArrayList<TestFunction>(batch.getTestFunctions());
                for (int from = 0; from < tests.size(); from += TOGETHER) {
                    int to = Math.min(tests.size(), from + TOGETHER);
                    boolean first = from == 0, last = to == tests.size();
                    Consumer<ServerLevel> before = level -> {
                        await(batch.getName(), level);
                        // A long run would otherwise reach nightfall, when residents stop working.
                        level.setDayTime(1000);
                        if (first) batch.runBeforeBatchFunction(level);
                    };
                    Consumer<ServerLevel> after = level -> {
                        if (last) batch.runAfterBatchFunction(level);
                        clear(batch.getName(), level);
                    };
                    smaller.add(new GameTestBatch(batch.getName() + (first && last ? "" : "/" + (from / TOGETHER + 1)),
                            tests.subList(from, to), before, after));
                }
            }
            batches.clear();
            for (int i = 0; i < Integer.getInteger("ia.smoke.times", 1); i++) batches.addAll(smaller);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Entities in a chunk that is not ticking yet cannot be found. 1.21 waits for the structure's chunks by itself. */
    private static void await(String batch, ServerLevel level) {
        var chunks = level.getForcedChunks().toLongArray();
        long limit = System.nanoTime() + 60_000_000_000L;
        for (long chunk : chunks) {
            var corner = new ChunkPos(chunk).getWorldPosition();
            while (!level.isPositionEntityTicking(corner)) {
                if (System.nanoTime() > limit) {
                    System.out.println("SMOKE WAIT " + batch + " started without all of its " + chunks.length + " chunks");
                    return;
                }
                if (!level.getChunkSource().pollTask()) LockSupport.parkNanos(200_000L);
            }
        }
    }

    private static void clear(String batch, ServerLevel overworld) {
        int entities = 0, chunks = 0;
        for (var level : overworld.getServer().getAllLevels()) {
            var left = new ArrayList<Entity>();
            level.getAllEntities().forEach(left::add);
            for (var entity : left) {
                if (entity instanceof Player || entity.isRemoved()) continue;
                entity.discard();
                entities++;
            }
            empty(level);
            for (long chunk : level.getForcedChunks().toLongArray()) {
                level.setChunkForced(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false);
                chunks++;
            }
        }
        System.out.println("SMOKE CLEAR " + batch + " entities=" + entities + " chunks=" + chunks);
    }

    /** Thieves search 64 blocks around them. They would rob a finished test's chests, or lose time on its empty ones. */
    private static void empty(ServerLevel level) {
        // Long routes run past the forced chunks and keep their own chunks loaded.
        var near = new HashSet<Long>();
        for (long forced : level.getForcedChunks().toLongArray())
            for (int dx = -6; dx <= 6; dx++)
                for (int dz = -6; dz <= 6; dz++) near.add(ChunkPos.asLong(ChunkPos.getX(forced) + dx, ChunkPos.getZ(forced) + dz));
        for (long at : near) {
            var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
            if (chunk == null) continue;
            for (var box : new ArrayList<>(chunk.getBlockEntities().values())) {
                if (!(box instanceof Container)) continue;
                Clearable.tryClear(box);
                level.setBlock(box.getBlockPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    private static void share(RegisterGameTestsEvent event) {
        var part = System.getProperty("ia.smoke.shard", "1/1").split("/");
        int index = Integer.parseInt(part[0]) - 1, count = Integer.parseInt(part[1]);
        var only = Pattern.compile(System.getProperty("ia.smoke.only", ""), Pattern.CASE_INSENSITIVE);
        var completed = new HashSet<>(List.of(System.getenv().getOrDefault("IA_SMOKE_SKIP_BATCHES", "").split("\n")));
        var batches = new TreeMap<String, List<Method>>();
        for (var scan : ModList.get().getAllScanData()) {
            var holders = scan.getAnnotations().stream().filter(a -> HOLDER.equals(a.annotationType())).toList();
            for (var holder : holders) {
                for (var method : load(holder.clazz().getClassName()).getDeclaredMethods()) {
                    var test = method.getAnnotation(GameTest.class);
                    if (test == null) event.register(method);
                    else if (only.matcher(method.getName()).find() && !completed.contains(test.batch()))
                        batches.computeIfAbsent(test.batch(), name -> new ArrayList<>()).add(method);
                }
            }
            // Forge registers whatever is still listed here after this event.
            scan.getAnnotations().removeAll(holders);
        }
        var load = new long[count];
        var order = new ArrayList<>(batches.values());
        order.sort(Comparator.comparingLong(SmokeShard::cost).reversed());
        int tests = 0;
        for (var batch : order) {
            int least = 0;
            for (int i = 1; i < count; i++) if (load[i] < load[least]) least = i;
            load[least] += cost(batch);
            if (least != index) continue;
            batch.forEach(event::register);
            tests += batch.size();
        }
        System.out.println("SMOKE SHARD " + (index + 1) + "/" + count + " tests=" + tests);
    }

    private static long cost(List<Method> batch) {
        return 60 + batch.stream().mapToInt(m -> m.getAnnotation(GameTest.class).timeoutTicks()).max().orElse(0);
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, true, SmokeShard.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
