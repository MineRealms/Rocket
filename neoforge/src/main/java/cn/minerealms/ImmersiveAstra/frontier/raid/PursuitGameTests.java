package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.frontier.vehicle.FrontierTestPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.frontier.exchange.Exchange;
import cn.minerealms.ImmersiveAstra.frontier.gear.FrontierGear;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.UUID;
import java.util.function.BiConsumer;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PursuitGameTests {
    private static void arena(GameTestHelper t, BiConsumer<FrontierTestPlayer, FrontierTestPlayer> test) {
        var level = t.getLevel();
        var origin = t.absolutePos(BlockPos.ZERO);
        var center = new net.minecraft.world.level.ChunkPos(origin).getMiddleBlockPosition(level.getMaxBuildHeight() - 22);
        t.assertTrue(level.isPositionEntityTicking(center), "Arena unavailable " + center);
        var p = new FrontierTestPlayer(level, new GameProfile(UUID.randomUUID(), "Marked"));
        var other = new FrontierTestPlayer(level, new GameProfile(UUID.randomUUID(), "Bystander"));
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
                var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(id)).orElse(null);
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

    private static void defeat(GameTestHelper t, FrontierTestPlayer player, Pursuer hunter) {
        var level = player.serverLevel();
        hunter.invulnerableTime = 0;
        hunter.hurt(level.damageSources().playerAttack(player), 10000);
        var gems = level.getEntitiesOfClass(ItemEntity.class, hunter.getBoundingBox().inflate(2),
                e -> e.getItem().is(Items.EMERALD));
        int amount = gems.stream().mapToInt(e -> e.getItem().getCount()).sum();
        t.assertTrue(!hunter.isAlive(), "Pursuer survived the killing blow");
        if (hunter.getType() == Raiders.ASSASSIN.get()) {
            t.assertTrue(gems.isEmpty(), "Assassin dropped " + amount + " emeralds");
        } else {
            t.assertTrue(amount >= 3 && amount <= 64, "Wrong judge bounty " + amount);
        }
        t.assertTrue(level.getEntitiesOfClass(ItemEntity.class, hunter.getBoundingBox().inflate(2),
                item -> item.getItem().isEnchanted()).isEmpty(), "Mirrored gear escaped into loot");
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
            t.assertTrue(p.getEffect(MobEffects.BLINDNESS).isInfiniteDuration()
                    && p.getEffect(MobEffects.DIG_SLOWDOWN).isInfiniteDuration()
                    && p.getEffect(MobEffects.DIG_SLOWDOWN).getAmplifier() == 1, "Timed pursuit effects");
            p.removeEffectsCuredBy(net.neoforged.neoforge.common.EffectCures.MILK);
            t.assertTrue(p.hasEffect(MobEffects.BLINDNESS) && p.hasEffect(MobEffects.DIG_SLOWDOWN)
                    && !p.removeEffect(MobEffects.BLINDNESS), "Milk or cleansing cancelled a pursuit");
            mob.setTarget(other);
            t.assertTrue(mob.getTarget() == p && !mob.doHurtTarget(other) && !mob.canAttack(other)
                    && !mob.hurt(p.damageSources().playerAttack(other), 100) && !mob.hurt(p.damageSources().fall(), 100)
                    && mob.getHealth() == 20, "A bystander or environment affected a private duel");
            mob.hurt(p.damageSources().playerAttack(p), 8);
            float hp = mob.getHealth();
            t.assertTrue(hp < 20 && hp > 0, "Target could not damage pursuer");
            p.addEffect(new MobEffectInstance(Exchange.WANTED, 600));
            Sin.advance(p, 1);
            t.assertTrue(mob.isRemoved() && Sin.active(p) == null, "Warrant did not suspend combat");
            t.assertTrue(!p.hasEffect(MobEffects.BLINDNESS) && !p.hasEffect(MobEffects.DIG_SLOWDOWN),
                    "Paused hunt left effects active");
            p.removeEffect(Exchange.WANTED);
            Sin.advance(p, 1);
            var resumed = Sin.active(p);
            t.assertTrue(resumed != null && resumed.getHealth() == hp && p.hasEffect(MobEffects.BLINDNESS)
                    && p.hasEffect(MobEffects.DIG_SLOWDOWN), "Resuming pursuit lost HP or debuffs");
            defeat(t, p, resumed);
            t.assertTrue(!p.hasEffect(MobEffects.BLINDNESS) && !p.hasEffect(MobEffects.DIG_SLOWDOWN),
                    "Assassin's effects survived defeat");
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
            t.assertTrue(Sin.points(p) == 0 && !p.hasEffect(MobEffects.BLINDNESS)
                    && !p.hasEffect(MobEffects.DIG_SLOWDOWN), "Judge did not clear sin and effects");
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_mirror")
    public static void mirror(GameTestHelper t) {
        arena(t, (p, other) -> {
            for (var slot : EquipmentSlot.values()) {
                if (slot == EquipmentSlot.BODY) continue;
                var gear = new ItemStack(switch (slot) {
                    case MAINHAND -> Items.DIAMOND_SWORD;
                    case OFFHAND -> Items.SHIELD;
                    case HEAD -> Items.DIAMOND_HELMET;
                    case CHEST, BODY -> Items.DIAMOND_CHESTPLATE;
                    case LEGS -> Items.DIAMOND_LEGGINGS;
                    case FEET -> Items.DIAMOND_BOOTS;
                });
                gear.enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 3);
                if (slot == EquipmentSlot.MAINHAND) {
                    gear.enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
                    gear.enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), 3);
                }
                if (slot == EquipmentSlot.CHEST) gear.enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION), 4);
                CustomData.update(DataComponents.CUSTOM_DATA, gear, tag -> tag.putString("Private", "not part of an enchantment"));
                p.setItemSlot(slot, gear);
            }
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400));
            for (int i = 0; i < 3; i++) Sin.increase(p, 0);
            var assassin = Sin.active(p);
            t.assertTrue(assassin != null, "Missing assassin");
            for (var slot : EquipmentSlot.values()) {
                if (slot == EquipmentSlot.BODY) continue;
                var copy = assassin.getItemBySlot(slot);
                t.assertTrue(copy.getTagEnchantments().equals(p.getItemBySlot(slot).getTagEnchantments())
                        && !copy.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains("Private") && copy.get(DataComponents.ATTRIBUTE_MODIFIERS).modifiers().isEmpty(),
                        "Incorrect enchantment mirror " + slot);
            }
            assassin.hurt(p.damageSources().playerAttack(p), 8);
            float health = assassin.getHealth();
            t.assertTrue(health > 12 && health < 20, "Copied protection failed");
            p.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            Sin.logout(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(p));
            Sin.advance(p, 1);
            var resumed = Sin.active(p);
            t.assertTrue(assassin.isRemoved() && resumed != null && resumed.getHealth() == health
                    && resumed.getMainHandItem().getEnchantmentLevel(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS)) == 5
                    && p.getEffect(MobEffects.BLINDNESS).isInfiniteDuration(), "Rejoin changed snapshot");
            p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            p.getMainHandItem().enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), 3);
            p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 500, 2));
            defeat(t, p, resumed);
            t.assertTrue(p.getEffect(MobEffects.BLINDNESS).getDuration() == 400
                    && p.getEffect(MobEffects.DIG_SLOWDOWN).getDuration() == 500
                    && p.getEffect(MobEffects.DIG_SLOWDOWN).getAmplifier() == 2, "Other effects lost");
            for (int i = 0; i < 7; i++) Sin.increase(p, 99);
            var judge = Sin.active(p);
            t.assertTrue(judge != null && judge.getMainHandItem().is(Items.NETHERITE_AXE)
                    && judge.getMainHandItem().getEnchantmentLevel(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING)) == 3
                    && judge.getItemBySlot(EquipmentSlot.CHEST).getEnchantmentLevel(
                    t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION)) == 4, "Judge did not copy latest gear");
            defeat(t, p, judge);
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_chase", timeoutTicks = 150)
    public static void chase(GameTestHelper t) {
        var level = t.getLevel();
        var center = new net.minecraft.world.level.ChunkPos(t.absolutePos(BlockPos.ZERO))
                .getMiddleBlockPosition(level.getMaxBuildHeight() - 24);
        var floor = BlockPos.betweenClosed(center.offset(-7, -1, -7), center.offset(7, -1, 7));
        var marked = new FrontierTestPlayer(level, new GameProfile(UUID.randomUUID(), "AmbushTarget")) {
            int hits;
            @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource src, float amount) {
                if (src.getEntity() instanceof Pursuer && Math.abs(amount - 13) < .01f) hits++;
                return true;
            }
        };
        marked.setGameMode(GameType.SURVIVAL);
        marked.moveTo(center, 0, 0);
        var sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 5);
        marked.setItemSlot(EquipmentSlot.MAINHAND, sword);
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

    private static FrontierTestPlayer respawn(GameTestHelper t, FrontierTestPlayer victim,
                                      net.minecraft.world.damagesource.DamageSource source) {
        // FrontierTestPlayer.die is a no-op. Run the same death hook and data transfer as ServerPlayer.
        victim.setHealth(0);
        t.assertTrue(!CommonHooks.onLivingDeath(victim, source), "Player death was cancelled");
        t.assertTrue(!victim.hasEffect(MobEffects.BLINDNESS) && !victim.hasEffect(MobEffects.DIG_SLOWDOWN),
                "Duel effects survived player death");
        var copy = new FrontierTestPlayer(victim.serverLevel(), victim.getGameProfile());
        copy.restoreFrom(victim, false);
        copy.setGameMode(GameType.SURVIVAL);
        copy.setPos(victim.position());
        return copy;
    }

    @GameTest(template = "drift_empty", batch = "sin_death")
    public static void deathEndsPursuit(GameTestHelper t) {
        arena(t, (p, other) -> {
            for (int i = 0; i < 3; i++) {
                Sin.increase(p, 99);
                Sin.increase(other, 0);
            }
            Sin.advance(p, 599);
            t.assertTrue(Sin.request(p, true), "Could not begin pursuit before the next roll");
            var assassin = Sin.active(p);
            var unrelated = Sin.active(other);
            t.assertTrue(assassin != null && unrelated != null, "Expected two independent pursuits");
            var survivor = respawn(t, p, p.damageSources().mobAttack(assassin));
            Sin.advance(survivor, 1);
            t.assertTrue(assassin.isRemoved() && Sin.active(survivor) == null && Sin.points(survivor) == 30
                    && !survivor.hasEffect(MobEffects.BLINDNESS) && !survivor.hasEffect(MobEffects.DIG_SLOWDOWN),
                    "Assassin returned on respawn");
            t.assertTrue(Sin.active(other) == unrelated && other.hasEffect(MobEffects.BLINDNESS)
                    && other.hasEffect(MobEffects.DIG_SLOWDOWN), "Death ended another player's pursuit");

            Sin.advance(survivor, 598);
            t.assertTrue(Sin.active(survivor) == null, "Death did not reset the timer");
            for (int i = 0; i < 7; i++) Sin.increase(survivor, 99);
            var judge = Sin.active(survivor);
            t.assertTrue(judge != null && judge.getType() == Raiders.JUDGE.get(), "Missing judge");
            var revived = respawn(t, survivor, survivor.damageSources().mobAttack(judge));
            Sin.advance(revived, 599);
            t.assertTrue(judge.isRemoved() && Sin.active(revived) == null && Sin.points(revived) == 100
                    && !revived.hasEffect(MobEffects.BLINDNESS) && !revived.hasEffect(MobEffects.DIG_SLOWDOWN),
                    "Judge returned early or cleared sin after killing player");
            t.assertTrue(revived.level().getEntitiesOfClass(ItemEntity.class, new AABB(revived.blockPosition()).inflate(10),
                    e -> e.getItem().is(Items.EMERALD)).isEmpty(), "Withdrawing awarded a bounty");
            Sin.advance(revived, 1);
            t.assertTrue(Sin.active(revived) != null && Sin.active(revived) != judge,
                    "A new pursuit was not allowed after ten minutes");

            other.addEffect(new MobEffectInstance(Exchange.WANTED, 600));
            Sin.advance(other, 1);
            var paused = respawn(t, other, other.damageSources().fall());
            Sin.advance(paused, 1);
            t.assertTrue(Sin.active(paused) == null && Sin.points(paused) == 30, "Paused hunt resumed after death");
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_mounted")
    public static void mountedAmbush(GameTestHelper t) {
        arena(t, (base, other) -> {
            var level = base.serverLevel();
            var pad = base.blockPosition();
            int index = 0;
            for (String name : new String[]{"anti_air_gun", "ground_machine_gun", "armored_vehicle",
                    "spring_tank", "space_fighter", "space_bomber"}) {
                boolean judge = ++index % 2 == 0;
                var p = new FrontierTestPlayer(level, new GameProfile(UUID.randomUUID(), "Driver")) {
                    int messages;
                    @Override public void displayClientMessage(Component text, boolean overlay) { messages++; }
                };
                p.setGameMode(GameType.SURVIVAL);
                p.moveTo(pad, 0, 0);
                p.tickCount = 7;
                var mount = BuiltInRegistries.ENTITY_TYPE.getOptional(Raiders.id(name)).orElseThrow().create(level);
                mount.moveTo(pad, 0, 0);
                t.assertTrue(level.addFreshEntity(mount) && p.startRiding(mount), "Could not operate " + name);
                for (int n = 0; n < (judge ? 10 : 3); n++) Sin.increase(p, 0);
                p.messages = 0;
                Sin.advance(p, Sin.INTERVAL);
                t.assertTrue(p.getVehicle() == mount && Sin.active(p) == null && !p.hasEffect(MobEffects.BLINDNESS)
                        && !p.hasEffect(MobEffects.DIG_SLOWDOWN) && p.messages == 0, "Revealed a queued hunt " + name);
                p.stopRiding();
                t.assertTrue(!p.startRiding(mount, true), "Swapping seats escaped a queued pursuit " + name);
                Sin.tick(new PlayerTickEvent.Post(p));
                var mob = Sin.active(p);
                t.assertTrue(mob != null && mob.getType() == (judge ? Raiders.JUDGE : Raiders.ASSASSIN).get()
                        && p.hasEffect(MobEffects.BLINDNESS) && p.hasEffect(MobEffects.DIG_SLOWDOWN)
                        && p.messages == 0, "No silent ambush on dismount " + name);
                t.assertTrue(!p.startRiding(mount, true) && !p.isPassenger(), "Forced boarding during hunt " + name);
                t.assertTrue(other.startRiding(mount, true), "Pursuit locked an unrelated player out of " + name);
                other.stopRiding();
                defeat(t, p, mob);
                t.assertTrue(p.startRiding(mount, true), "Boarding still blocked after victory " + name);
                mount.discard();
            }
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_vehicle_lifecycle")
    public static void vehicleLifecycle(GameTestHelper t) {
        arena(t, (p, other) -> {
            var level = p.serverLevel();
            var craft = cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.FIGHTER.get().create(level);
            craft.moveTo(p.blockPosition(), 0, 0);
            level.addFreshEntity(craft);
            for (int i = 0; i < 10; i++) Sin.increase(p, 99);
            var survivor = respawn(t, p, p.damageSources().fall());
            t.assertTrue(survivor.startRiding(craft, true), "Death did not unlock aircraft");
            Sin.advance(survivor, Sin.INTERVAL);
            t.assertTrue(Sin.active(survivor) == null && !survivor.hasEffect(MobEffects.BLINDNESS), "Timer fired in seat");
            Sin.logout(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(survivor));
            survivor.stopRiding();
            t.assertTrue(survivor.startRiding(craft, true), "Could not restore saved flight");
            survivor.addEffect(new MobEffectInstance(Exchange.WANTED, 600));
            survivor.stopRiding();
            Sin.advance(survivor, 1);
            t.assertTrue(Sin.active(survivor) == null, "Dismount bypassed exchange warrant");
            survivor.removeEffect(Exchange.WANTED);
            Sin.advance(survivor, 1);
            var judge = Sin.active(survivor);
            t.assertTrue(judge != null && judge.getType() == Raiders.JUDGE.get(), "Timed judge dropped from queue");
            var boat = EntityType.BOAT.create(level);
            boat.moveTo(survivor.blockPosition(), 0, 0);
            t.assertTrue(survivor.startRiding(boat, true), "Civilian transport blocked");
            survivor.stopRiding();
            boat.discard();
            craft.discard();
            defeat(t, survivor, judge);
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_ward")
    public static void spellWard(GameTestHelper t) {
        arena(t, (p, other) -> {
            var types = p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
            for (int n = 0; n < 10; n++) {
                Sin.increase(p, 0);
                if (n != 2 && n != 9) continue;
                var hunter = Sin.active(p);
                float full = hunter.getHealth();
                for (String id : new String[]{"minecraft:magic", "minecraft:indirect_magic", "thaumcraft:focus_direct",
                        "thaumcraft:focus_explosion", "thaumcraft:focus_fireball", "thaumcraft:focus_indirect_magic",
                        "thaumcraft:focus_mob_attack", "thaumcraft:focus_projectile", "tainted_magic:nightshade",
                        "botania:relic_damage", "thaumictinkerer:cursed_spirit_blade"}) {
                    var key = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.parse(id));
                    if (!types.containsKey(key) && !id.startsWith("minecraft:")) continue;
                    var spell = new DamageSource(types.getHolderOrThrow(key), p, p);
                    t.assertTrue(!hunter.hurt(spell, 100) && hunter.getHealth() == full, "Unblocked spell " + id);
                }
                var burstType = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("botania:mana_burst")).orElse(null);
                if (burstType != null) {
                    var burst = burstType.create(p.level());
                    var disguised = new DamageSource(types.getHolderOrThrow(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK),
                            burst, p);
                    t.assertTrue(!hunter.hurt(disguised, 100), "Magic projectile disguised as physical damage");
                    burst.discard();
                }
                t.assertTrue(!hunter.addEffect(new MobEffectInstance(MobEffects.POISON, 140), p)
                        && !hunter.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 140), p),
                        "Hostile potion bypassed ward");
                var arrow = new net.minecraft.world.entity.projectile.Arrow(p.level(), p, new ItemStack(Items.ARROW), null);
                t.assertTrue(hunter.hurt(p.damageSources().arrow(arrow, p), 2) && hunter.getHealth() < full,
                        "Physical arrows were blocked by magic ward");
                defeat(t, p, hunter);
            }
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_rifles")
    public static void rifles(GameTestHelper t) {
        arena(t, (base, other) -> {
            var level = base.serverLevel();
            var at = base.blockPosition();
            var marked = new FrontierTestPlayer(level, new GameProfile(UUID.randomUUID(), "RangeTarget")) {
                int shots;
                @Override public boolean hurt(DamageSource source, float amount) {
                    if (source.getEntity() instanceof Pursuer && amount == 7) shots++;
                    return true;
                }
            };
            marked.moveTo(at.north(5), 0, 0);
            marked.setGameMode(GameType.SURVIVAL);
            level.addNewPlayer(marked);
            try {
                for (int n = 0; n < 10; n++) {
                    Sin.increase(marked, 0);
                    if (n != 2 && n != 9) continue;
                    var hunter = Sin.active(marked);
                    hunter.moveTo(at.south(5), 180, 0);
                    int before = marked.shots;
                    var blocker = EntityType.VILLAGER.create(level);
                    blocker.setNoAi(true);
                    blocker.moveTo(at, 0, 0);
                    level.addFreshEntity(blocker);
                    double startX = hunter.getX();
                    hunter.setOnGround(true);
                    // ServerLevel increments age before ticking a mob. This arena advances just the hunter.
                    for (int i = 0; i < 12; i++) {
                        hunter.tickCount++;
                        hunter.tick();
                    }
                    t.assertTrue(hunter.getMainHandItem().is(FrontierGear.LASER.get()) && marked.shots == before,
                            "Did not draw rifle or fired through bystander");
                    for (int i = 0; i < 38 && marked.shots == before; i++) {
                        hunter.tickCount++;
                        hunter.tick();
                    }
                    t.assertTrue(Math.abs(hunter.getX() - startX) > .8 && marked.shots == before + 1
                                    && blocker.getHealth() == blocker.getMaxHealth() && !blocker.isOnFire(),
                            "Expected clear shot after flanking, dx=" + (hunter.getX() - startX)
                                    + " shots=" + (marked.shots - before) + " age=" + hunter.tickCount);
                    blocker.discard();
                    hunter.moveTo(marked.blockPosition().south(), 0, 0);
                    hunter.customServerAiStep();
                    t.assertTrue(hunter.getMainHandItem().is(n == 2 ? Items.NETHERITE_SWORD : Items.NETHERITE_AXE),
                            "Failed to return to melee");
                    defeat(t, marked, hunter);
                }
            } finally {
                level.removePlayerImmediately(marked, Entity.RemovalReason.DISCARDED);
            }
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_bailout")
    public static void bailout(GameTestHelper t) {
        arena(t, (p, other) -> {
            var level = p.serverLevel();
            var ground = p.blockPosition();
            var craft = cn.minerealms.ImmersiveAstra.frontier.vehicle.ArmoredVehicles.BOMBER.get().create(level);
            craft.moveTo(ground.above(15), 0, 0);
            p.moveTo(ground.above(15), 0, 0);
            t.assertTrue(level.addFreshEntity(craft) && p.startRiding(craft), "Missing high-altitude bomber");
            for (int n = 0; n < 3; n++) Sin.increase(p, 0);
            craft.discard();
            p.tickCount = 5;
            Sin.tick(new PlayerTickEvent.Post(p));
            t.assertTrue(Sin.active(p) == null && !p.hasEffect(MobEffects.BLINDNESS), "Encounter spawned in midair");
            p.moveTo(ground, 0, 0);
            Sin.advance(p, 1);
            t.assertTrue(Sin.active(p) != null && p.hasEffect(MobEffects.BLINDNESS), "Landing lost queued assault");
            defeat(t, p, Sin.active(p));
        });
    }

    @GameTest(template = "drift_empty", batch = "sin_blink")
    public static void blink(GameTestHelper t) {
        arena(t, (p, other) -> {
            var level = t.getLevel();
            var at = p.blockPosition();
            var sword = new ItemStack(Items.IRON_SWORD);
            sword.enchant(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 3);
            p.setItemSlot(EquipmentSlot.MAINHAND, sword);
            for (int i = 0; i < 3; i++) Sin.increase(p, 0);
            var hunter = Sin.active(p);
            hunter.hurt(p.damageSources().playerAttack(p), 4);
            float hp = hunter.getHealth();
            var wall = BlockPos.betweenClosed(at.offset(-4, 0, 3), at.offset(4, 3, 3));
            for (var pos : wall) level.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), 2);
            hunter.moveTo(at.south(6), 0, 0);
            for (int i = 0; i < 59; i++) hunter.customServerAiStep();
            t.assertTrue(hunter.blockPosition().equals(at.south(6)), "Blinked on a short occlusion");
            hunter.customServerAiStep();
            t.assertTrue(Sin.active(p) == hunter && hunter.hasLineOfSight(p) && hunter.getHealth() == hp
                    && hunter.getMainHandItem().getEnchantmentLevel(t.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS)) == 3
                    && Incursions.safe(level, hunter.blockPosition()), "Blink lost health, equipment or line of sight");
            for (var pos : wall) {
                t.assertTrue(level.getBlockState(pos).is(Blocks.OBSIDIAN), "Pursuer broke the wall");
                level.removeBlock(pos, false);
            }
            defeat(t, p, hunter);
            for (int i = 0; i < 7; i++) Sin.increase(p, 99);
            var judge = Sin.active(p);
            // Beyond the 32-block limit, but still inside the chunks that a ticking arena keeps loaded.
            judge.moveTo(at.east(36), 0, 0);
            Sin.advance(p, 1);
            t.assertTrue(Sin.active(p) == judge && judge.distanceToSqr(p) < 100, "Judge could not catch up");
            defeat(t, p, judge);
        });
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
            p.addEffect(new MobEffectInstance(Exchange.WANTED, 600));
            t.assertTrue(item.finishUsingItem(drink, p.level(), p) == drink && Sin.active(p) == null,
                    "Potion bypassed exchange warrant");
            for (int i = 0; i < 7; i++) Sin.increase(p, 0);
            Sin.advance(p, 600);
            t.assertTrue(Sin.points(p) == 100 && Sin.active(p) == null, "Warrant paused score or failed to pause pursuit");
            p.removeEffect(Exchange.WANTED);
            Sin.advance(p, 1);
            t.assertTrue(Sin.active(p) != null && Sin.active(p).getType() == Raiders.JUDGE.get(), "Missing deferred judge");
            var original = Sin.active(p);
            var revived = respawn(t, p, p.damageSources().fall());
            Sin.advance(revived, 1);
            t.assertTrue(original.isRemoved() && Sin.active(revived) == null && Sin.points(revived) == 100,
                    "Falling did not end the judge pursuit");
            var bottle = item.finishUsingItem(drink, revived.level(), revived);
            var next = Sin.active(revived);
            t.assertTrue(bottle.is(Items.GLASS_BOTTLE) && next != null && next != original
                    && next.getType() == Raiders.JUDGE.get(), "Potion did not start a new pursuit");
            defeat(t, revived, next);
            t.assertTrue(Sin.points(revived) == 0, "Full sin remained");
        });
    }
}
