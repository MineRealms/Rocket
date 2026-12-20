package audit;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Run on a fresh flat dedicated server only. Keep every subject loaded with normal AI. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class AlienLoad {
    private static final String[] TYPES = {"lunar_villager", "pump_engineer", "ice_porter", "mars_city_grower",
            "venus_resident", "mercury_solar_clerk", "europa_medusan", "proxima_grove_tender",
            "proxima_ant_scout", "proxima_ant_grower"};
    private static final int[] TIERS = {0, 20, 80, 200};
    private static final long[] samples = new long[Integer.getInteger("astra.residentTicks", 400)];
    private static final List<PathfinderMob> crowd = new ArrayList<>();
    private static int tier, tick = -1;
    private static long start, wall;
    private static int[] ages;
    private static int walking, routes;
    private static final Object[] paths = new Object[TIERS[TIERS.length - 1]];
    private static BlockPos center(int group) {
        return new BlockPos((group % 4) * 24, -60, (group / 4) * 24);
    }

    @SubscribeEvent
    public static void measure(TickEvent.ServerTickEvent event) {
        if (!Boolean.getBoolean("astra.residentTrial") || tier == TIERS.length) return;
        if (event.phase == TickEvent.Phase.START) {
            start = System.nanoTime();
            if (tick == 0) wall = start;
            return;
        }
        long elapsed = System.nanoTime() - start;
        ServerLevel level = event.getServer().overworld();
        if (Boolean.getBoolean("astra.verifyResidents")) {
            if (++tick < 120) return;
            int restored = 0, records = 0;
            for (int i = 0; i < TIERS[TIERS.length - 1]; i++) {
                var entity = level.getEntity(new UUID(54321, i + 300));
                if (entity instanceof PathfinderMob mob && mob.isAlive() && mob.tickCount > 0) {
                    restored++;
                    if (mob.getPersistentData().contains("AstraResidentLessons")) records++;
                }
            }
            LogUtils.getLogger().info("ALIEN_RELOADED active={} memories={}", restored, records);
            if (restored != TIERS[TIERS.length - 1] || records == 0) throw new AssertionError("Missing saved residents");
            tier = TIERS.length;
            LogUtils.getLogger().info("ALIEN_TRIAL_END");
            return;
        }
        if (tick == -1) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, event.getServer());
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, event.getServer());
            level.setDayTime(2000);
            for (int x = -2; x <= 6; x++) for (int z = -2; z <= 5; z++)
                level.setChunkForced(x, z, true);
            if (Boolean.getBoolean("astra.residentPlayers")) {
                for (int i = 0; i < 2; i++) {
                    var player = new FakePlayer(level, new GameProfile(new UUID(54321, 50 + i), "Observer" + i));
                    player.setPos(9.5 + i * 38, -60, 13.5);
                    level.addNewPlayer(player);
                }
                LogUtils.getLogger().info("ALIEN_SIMULATED_PLAYERS count={}", level.players().size());
            }
            begin(level);
            return;
        }
        if (tick == -2) {
            ages = crowd.stream().mapToInt(mob -> mob.tickCount).toArray();
            tick = 0;
            return;
        }
        if (tick < 0) { tick++; return; }
        if (tick % 80 == 0) for (int i = 0; i < crowd.size() / 20; i++) {
            BlockPos p = center(i);
            level.addFreshEntity(new ItemEntity(level, p.getX() + 4.5, p.getY(), p.getZ(), new ItemStack(Items.EMERALD, 2)));
            var patient = crowd.get(i * 20 + (tick / 80) % 20);
            patient.setHealth(patient.getMaxHealth() * .5f);
        }
        for (int i = 0; i < crowd.size(); i++) {
            var nav = crowd.get(i).getNavigation();
            if (tick % 20 == 0 && !nav.isDone()) walking++;
            if (paths[i] != nav.getPath()) {
                paths[i] = nav.getPath();
                if (!nav.isDone()) routes++;
            }
        }
        samples[tick++] = elapsed;
        if (tick < samples.length) return;
        double seconds = (System.nanoTime() - wall) * 1e-9;
        Arrays.sort(samples);
        int active = 0;
        for (int i = 0; i < crowd.size(); i++) {
            var mob = crowd.get(i);
            if (mob.isAlive() && !mob.isNoAi() && mob.tickCount - ages[i] == samples.length) active++;
        }
        LogUtils.getLogger().info("ALIEN_TRIAL count={} active={} ticks={} TPS={} avg={} p50={} p95={} p99={} max={} slow={} movingSamples={}",
                crowd.size(), active, tick, Math.round(100.0 * (tick - 1) / seconds) / 100.0,
                Arrays.stream(samples).average().orElseThrow() / 1e6, samples[tick / 2 - 1] / 1e6, samples[tick * 95 / 100 - 1] / 1e6,
                samples[tick * 99 / 100 - 1] / 1e6, samples[tick - 1] / 1e6, Arrays.stream(samples).filter(n -> n > 50000000).count(), walking);
        var vm = Runtime.getRuntime();
        LogUtils.getLogger().info("ALIEN_ACTIVITY routes={} usedHeapMiB={}", routes, (vm.totalMemory() - vm.freeMemory()) >> 20);
        var experienced = crowd.stream().filter(m -> m.getPersistentData().contains("AstraResidentLessons")).toList();
        if (!experienced.isEmpty()) {
            var first = experienced.get(0);
            LogUtils.getLogger().info("ALIEN_MEMORY count={} sample={} keys={}", experienced.size(),
                    first.getUUID(), first.getPersistentData().getCompound("AstraResidentLessons").getAllKeys());
        }
        if (active != crowd.size()) throw new AssertionError("Inactive NPCs: " + (crowd.size() - active));
        if (++tier == TIERS.length) LogUtils.getLogger().info("ALIEN_TRIAL_END");
        else begin(level);
    }

    private static void begin(ServerLevel level) {
        for (int i = crowd.size(); i < TIERS[tier]; i++) {
            BlockPos p = center(i / 20);
            if (i % 20 == 0) {
                level.setBlockAndUpdate(p.west(), Civilization.HOOFPRINTS.get().defaultBlockState());
                level.setBlockAndUpdate(p, Blocks.BARREL.defaultBlockState());
                ((BarrelBlockEntity) level.getBlockEntity(p)).setItem(0, new ItemStack(Items.BREAD, 64));
            }
            var id = new ResourceLocation(IA.MODID, TYPES[i % TYPES.length]);
            var mob = (PathfinderMob) ForgeRegistries.ENTITY_TYPES.getValue(id).create(level);
            mob.setUUID(new UUID(54321, i + 300));
            mob.setPersistenceRequired();
            mob.restrictTo(p.west(), 10);
            mob.moveTo(p.getX() + (i % 5) * 3 - 5.5, p.getY(), p.getZ() + (i / 5 % 4) * 3 - 4.5, 0, 0);
            if (!(mob instanceof ResidentBehavior.Resident r) || r.residentBehavior() == null || !level.addFreshEntity(mob))
                throw new AssertionError(id);
            crowd.add(mob);
        }
        walking = routes = 0;
        tick = -101;
    }
}
