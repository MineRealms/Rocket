package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.UUID;
import java.util.function.BiConsumer;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class PursuitGameTests {
    private static void arena(GameTestHelper t, BiConsumer<FakePlayer, FakePlayer> test) {
        var level = t.getLevel();
        var origin = t.absolutePos(BlockPos.ZERO);
        var center = new net.minecraft.world.level.ChunkPos(origin).getMiddleBlockPosition(level.getMaxBuildHeight() - 22);
        t.assertTrue(level.isPositionEntityTicking(center), "Arena unavailable " + center);
        var p = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Marked"));
        var other = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Bystander"));
        p.setGameMode(GameType.SURVIVAL);
        other.setGameMode(GameType.SURVIVAL);
        p.setPos(center.getCenter());
        other.setPos(center.east().getCenter());
        var floor = BlockPos.betweenClosed(center.offset(-9, -1, -9), center.offset(9, -1, 9));
        for (var pos : floor) level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        try {
            test.accept(p, other);
        } finally {
            for (var e : level.getEntitiesOfClass(Entity.class, new AABB(center).inflate(12))) {
                if (e instanceof Pursuer || e instanceof ItemEntity) e.discard();
            }
            for (var pos : floor) level.removeBlock(pos, false);
        }
        t.succeed();
    }

    @GameTest(template = "drift_empty", batch = "sin_civilians")
    public static void civilians(GameTestHelper t) {
        arena(t, (p, other) -> {
            var level = p.serverLevel();
            for (String id : new String[]{"minecraft:villager", "minecraft:wandering_trader",
                    "immersiveastra:proxima_ant_grower", "immersiveastra:interstellar_banker",
                    "immersiveastra:interstellar_trader", "immersiveastra:exchange_guard",
                    "immersiveastra:proxima_fungal_guard", "immersiveastra:proxima_fungal_king",
                    "immersiveastra:interstellar_raider", "immersiveastra:elite_interstellar_raider",
                    "minecraft:cow", "minecraft:zombie", "astrathief:thief", "bandfolk:rebel"}) {
                var type = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.parse(id));
                if (type == null && (id.startsWith("astrathief:") || id.startsWith("bandfolk:"))) continue;
                t.assertTrue(type != null, "Unknown NPC " + id);
                var mob = (LivingEntity)type.create(level);
                boolean innocent = mob instanceof net.minecraft.world.entity.npc.AbstractVillager
                        || id.endsWith("ant_grower") || id.endsWith("interstellar_trader") || id.endsWith("exchange_guard");
                t.assertTrue(Sin.civilian(mob) == innocent, "Wrong sin classification " + id);
                mob.discard();
            }
            var trader = EntityType.WANDERING_TRADER.create(level);
            trader.setPos(p.position());
            level.addFreshEntity(trader);
            trader.hurt(level.damageSources().playerAttack(p), 1000);
            t.assertTrue(Sin.points(p) == 10 && Sin.points(other) == 0, "Kill credit leaked");
            trader.discard();
            var raider = Raiders.REGULAR.get().create(level);
            raider.setPos(p.position());
            level.addFreshEntity(raider);
            raider.hurt(level.damageSources().playerAttack(p), 1000);
            t.assertTrue(Sin.points(p) == 10, "Killing a raider raised sin");
            raider.discard();
        });
    }

    private static void defeat(GameTestHelper t, FakePlayer player, Pursuer hunter) {
        var level = player.serverLevel();
        hunter.invulnerableTime = 0;
        hunter.hurt(level.damageSources().playerAttack(player), 10000);
        var gems = level.getEntitiesOfClass(ItemEntity.class, hunter.getBoundingBox().inflate(2),
                e -> e.getItem().is(Items.EMERALD));
        int amount = gems.stream().mapToInt(e -> e.getItem().getCount()).sum();
        t.assertTrue(!hunter.isAlive() && amount >= 3 && amount <= 64, "Wrong bounty " + amount);
        gems.forEach(Entity::discard);
        hunter.discard();
    }

    @GameTest(template = "drift_empty", batch = "sin_duel")
    public static void duel(GameTestHelper t) {
        arena(t, (p, other) -> {
            int[] odds = {0,0,0,10,18,26,34,42,50,58,100};
            for (int i = 0; i < odds.length; i++) t.assertTrue(Sin.chance(10 * i) == odds[i], "Odds " + i);
            p.getAttribute(Attributes.ARMOR).setBaseValue(20);
            Sin.increase(p, 0);
            Sin.increase(p, 0);
            t.assertTrue(Sin.active(p) == null, "Premature ambush");
            Sin.increase(p, 9);
            var mob = Sin.active(p);
            t.assertTrue(mob != null && mob.getTarget() == p && mob.getMaxHealth() == 20 && mob.getArmorValue() == 20
                    && mob.getAttributeValue(Attributes.ATTACK_DAMAGE) == 10, "Assassin stats or target");
            t.assertTrue(p.hasEffect(MobEffects.BLINDNESS) && p.hasEffect(MobEffects.DIG_SLOWDOWN)
                    && !other.hasEffect(MobEffects.BLINDNESS) && !other.hasEffect(MobEffects.DIG_SLOWDOWN), "Debuff leak");
            mob.setTarget(other);
            t.assertTrue(mob.getTarget() == p && !mob.doHurtTarget(other) && !mob.canAttack(other)
                    && !mob.hurt(p.damageSources().playerAttack(other), 100) && !mob.hurt(p.damageSources().fall(), 100)
                    && mob.getHealth() == 20, "A bystander or environment affected a private duel");
            mob.hurt(p.damageSources().playerAttack(p), 8);
            float hp = mob.getHealth();
            t.assertTrue(hp < 20 && hp > 0, "Target could not damage pursuer");
            p.addEffect(new MobEffectInstance(Exchange.WANTED.get(), 600));
            Sin.advance(p, 1);
            t.assertTrue(mob.isRemoved() && Sin.active(p) == null, "Warrant did not suspend combat");
            p.removeEffect(Exchange.WANTED.get());
            p.removeEffect(MobEffects.BLINDNESS);
            Sin.advance(p, 1);
            var resumed = Sin.active(p);
            t.assertTrue(resumed != null && resumed.getHealth() == hp && !p.hasEffect(MobEffects.BLINDNESS),
                    "Resuming pursuit rerolled HP or debuffs");
            defeat(t, p, resumed);
            t.assertTrue(Sin.points(p) == 30 && Sin.active(p) == null, "Assassin reset score");
            for (int i = 0; i < 6; i++) Sin.increase(p, 99);
            Sin.advance(p, 599);
            t.assertTrue(Sin.active(p) == null, "Early timed pursuit");
            long seed = 0;
            while (RandomSource.create(seed).nextInt(100) >= 58) seed++;
            p.getRandom().setSeed(seed);
            Sin.advance(p, 1);
            mob = Sin.active(p);
            t.assertTrue(mob != null && mob.getMaxHealth() == 44 && mob.getAttributeValue(Attributes.ATTACK_DAMAGE) == 15,
                    "Ten minute pursuit or high tier");
            Sin.increase(p, 99);
            var judge = Sin.active(p);
            t.assertTrue(mob.isRemoved() && judge != null && judge.getType() == Raiders.JUDGE.get()
                    && judge.getMaxHealth() == 50 && judge.getArmorValue() == 50, "100 did not replace assassin with judge");
            Sin.increase(p, 0);
            t.assertTrue(Sin.active(p) == judge && Sin.points(p) == 100, "Stacked pursuit");
            defeat(t, p, judge);
            t.assertTrue(Sin.points(p) == 0, "Judge did not clear sin");
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_chase", timeoutTicks = 150)
    public static void chase(GameTestHelper t) {
        var level = t.getLevel();
        var center = new net.minecraft.world.level.ChunkPos(t.absolutePos(BlockPos.ZERO))
                .getMiddleBlockPosition(level.getMaxBuildHeight() - 24);
        var floor = BlockPos.betweenClosed(center.offset(-7, -1, -7), center.offset(7, -1, 7));
        var marked = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "AmbushTarget")) {
            int hits;
            @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource src, float amount) {
                if (src.getEntity() instanceof Pursuer && amount >= 10 && amount <= 15) hits++;
                return true;
            }
        };
        marked.setGameMode(GameType.SURVIVAL);
        marked.moveTo(center, 0, 0);
        for (var pos : floor) level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        Sin.increase(marked, 99);
        Sin.increase(marked, 99);
        Sin.increase(marked, 0);
        var hunter = Sin.active(marked);
        t.assertTrue(hunter != null, "No pursuer on a clear floor");
        double initial = hunter.distanceToSqr(marked);
        t.startSequence().thenWaitUntil(() -> t.assertTrue(marked.hits > 0 && hunter.distanceToSqr(marked) < initial,
                "No melee hit: distance=" + hunter.distanceToSqr(marked) + " age=" + hunter.tickCount))
                .thenExecute(() -> {
                    hunter.discard();
                    for (var pos : floor) level.removeBlock(pos, false);
                }).thenSucceed();
    }

    @GameTest(template = "drift_empty", batch = "sin_potion")
    public static void potion(GameTestHelper t) {
        arena(t, (p, other) -> {
            var item = Raiders.ASSASSIN_POTION.get();
            var drink = new ItemStack(item);
            for (int score = 0; score < 30; score += 10) {
                t.assertTrue(item.finishUsingItem(drink, p.level(), p) == drink && Sin.points(p) == score
                        && Sin.active(p) == null && !p.hasEffect(MobEffects.BLINDNESS)
                        && !p.hasEffect(MobEffects.DIG_SLOWDOWN), "Potion bypassed minimum at " + score);
                Sin.increase(p, 99);
            }
            p.setGameMode(GameType.CREATIVE);
            p.setShiftKeyDown(true);
            t.assertTrue(item.finishUsingItem(drink, p.level(), p) == drink, "Creative potion consumed");
            var mob = Sin.active(p);
            t.assertTrue(mob != null && mob.getType() == Raiders.ASSASSIN.get() && mob.getTarget() == p,
                    "Creative drink did not lock onto the drinker");
            item.finishUsingItem(drink, p.level(), p);
            t.assertTrue(Sin.active(p) == mob, "Drinking repeatedly spawned another assassin");
            defeat(t, p, mob);
            t.assertTrue(Sin.points(p) == 30, "Potion changed score");
            p.setGameMode(GameType.SURVIVAL);
            p.addEffect(new MobEffectInstance(Exchange.WANTED.get(), 600));
            t.assertTrue(item.finishUsingItem(drink, p.level(), p) == drink && Sin.active(p) == null,
                    "Potion bypassed exchange warrant");
            for (int i = 0; i < 7; i++) Sin.increase(p, 0);
            Sin.advance(p, 600);
            t.assertTrue(Sin.points(p) == 100 && Sin.active(p) == null, "Warrant paused score or failed to pause pursuit");
            p.removeEffect(Exchange.WANTED.get());
            Sin.advance(p, 1);
            t.assertTrue(Sin.active(p) != null && Sin.active(p).getType() == Raiders.JUDGE.get(), "Missing deferred judge");
            Sin.death(new net.minecraftforge.event.entity.living.LivingDeathEvent(p, p.damageSources().fall()));
            t.assertTrue(Sin.active(p) == null && Sin.points(p) == 100, "Death reset sin");
            p.setShiftKeyDown(false);
            var bottle = item.finishUsingItem(drink, p.level(), p);
            t.assertTrue(bottle.is(Items.GLASS_BOTTLE) && Sin.active(p) != null
                    && Sin.active(p).getType() == Raiders.JUDGE.get(), "Full sin potion failed to summon judge");
            defeat(t, p, Sin.active(p));
            t.assertTrue(Sin.points(p) == 0, "Full sin remained");
        });
    }
}
