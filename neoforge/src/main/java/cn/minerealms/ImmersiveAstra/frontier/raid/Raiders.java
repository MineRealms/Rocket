package cn.minerealms.ImmersiveAstra.frontier.raid;

import cn.minerealms.ImmersiveAstra.frontier.exchange.ExchangeLaw;

import cn.minerealms.ImmersiveAstra.Astra;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.*;

import java.util.List;
import java.util.Set;

@EventBusSubscriber(modid = Astra.MOD_ID)
public final class Raiders {
    private Raiders() {}

    static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath(Astra.MOD_ID, name); }

    private static final DeferredRegister<EntityType<?>> MOBS = DeferredRegister.create(Registries.ENTITY_TYPE, Astra.MOD_ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, Astra.MOD_ID);
    private static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Astra.MOD_ID);
    private static final DeferredRegister<MapCodec<? extends BiomeModifier>> MODIFIERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, Astra.MOD_ID);
    static final DeferredHolder<MapCodec<? extends BiomeModifier>, MapCodec<Spawns>> SPAWNS = MODIFIERS.register("raider_spawns", () -> MapCodec.unit(new Spawns()));
    public static final DeferredHolder<EntityType<?>, EntityType<StarRaider>> REGULAR = mob("interstellar_raider", 0x323440, 0xf56636);
    public static final DeferredHolder<EntityType<?>, EntityType<StarRaider>> ELITE = mob("elite_interstellar_raider", 0x54172c, 0xffd854);
    static final DeferredHolder<MobEffect, MobEffect> OMEN = EFFECTS.register("interstellar_omen",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0xbd233c) {});
    static final DeferredHolder<Item, Item> POTION = ITEMS.register("interstellar_omen_potion", OmenPotion::new);
    static final DeferredHolder<Item, Item> ASSASSIN_POTION = ITEMS.register("assassin_potion", AssassinPotion::new);
    public static final DeferredHolder<EntityType<?>, EntityType<Pursuer>> ASSASSIN = pursuer("interstellar_assassin");
    public static final DeferredHolder<EntityType<?>, EntityType<Pursuer>> JUDGE = pursuer("grand_judge");

    // A pursuit is saved once on the player. The physical attacker is only its live representation.
    private static DeferredHolder<EntityType<?>, EntityType<Pursuer>> pursuer(String name) {
        return MOBS.register(name, () -> EntityType.Builder.of(Pursuer::new, MobCategory.MONSTER)
                .sized(.63f, 1.94f).clientTrackingRange(9).noSave().noSummon().build(id(name).toString()));
    }
    private static final TagKey<Biome> HABITATS = TagKey.create(Registries.BIOME, id("raider_habitats"));
    private static final TagKey<EntityType<?>> NIGHT_MOBS = TagKey.create(Registries.ENTITY_TYPE, id("night_hostiles"));
    static final Set<String> PLANETS = Set.of("gcyr:luna", "gcyr:venus", "gcyr:mars", "gcyr:mercury",
            "gcyr:proxima_centauri_b", "immersiveastra:ceres", "immersiveastra:io", "immersiveastra:europa",
            "immersiveastra:ganymede", "immersiveastra:enceladus", "immersiveastra:titan",
            "immersiveastra:pluto", "immersiveastra:barnarda_c");

    private static DeferredHolder<EntityType<?>, EntityType<StarRaider>> mob(String name, int suit, int visor) {
        var type = MOBS.register(name, () -> EntityType.Builder.of(StarRaider::new, MobCategory.MONSTER)
                .sized(.63f, 1.94f).clientTrackingRange(9).build(id(name).toString()));
        ITEMS.register(name + "_spawn_egg", () -> new DeferredSpawnEggItem(type, suit, visor, new Item.Properties()));
        return type;
    }

    public static void register(IEventBus bus) {
        MOBS.register(bus);
        ITEMS.register(bus);
        EFFECTS.register(bus);
        MODIFIERS.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(REGULAR.get(), StarRaider.attributes(false).build());
            event.put(ELITE.get(), StarRaider.attributes(true).build());
            event.put(ASSASSIN.get(), Pursuer.attributes().build());
            event.put(JUDGE.get(), Pursuer.attributes().build());
        });
        bus.addListener((RegisterSpawnPlacementsEvent event) -> {
            for (var type : List.of(REGULAR, ELITE))
                event.register(type.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        Raiders::nightSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
    }

    private static final ResourceKey<Structure> OUTPOST =
            ResourceKey.create(Registries.STRUCTURE, id("interstellar_raider_outpost"));

    public static boolean atOutpost(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.structureManager().getStructureWithPieceAt(pos, holder -> holder.is(OUTPOST)).isValid();
    }

    public static boolean surfaceWorld(Level level) {
        return level.dimension() == Level.OVERWORLD || PLANETS.contains(level.dimension().location().toString());
    }

    static boolean night(long time) {
        long t = Math.floorMod(time, 24000L);
        return t >= 13000 && t < 23000;
    }

    static boolean nightSpawn(EntityType<StarRaider> type, ServerLevelAccessor world, MobSpawnType reason,
                              BlockPos pos, RandomSource random) {
        var level = world.getLevel();
        return surfaceWorld(level) && level.getDifficulty() != Difficulty.PEACEFUL && night(level.getDayTime())
                && !ExchangeLaw.protectedBlock(level, pos)
                && world.getBrightness(LightLayer.BLOCK, pos) == 0
                && pos.getY() == world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ())
                && Mob.checkMobSpawnRules(type, world, reason, pos, random)
                && (level.dimension() == Level.OVERWORLD || offworldRoll(world, pos, random));
    }

    // Without a local zombie entry the two raiders can otherwise win every single
    // monster roll. Leave the weight of the missing zombies as empty attempts.
    private static boolean offworldRoll(ServerLevelAccessor world, BlockPos pos, RandomSource random) {
        var entries = world.getBiome(pos).value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
        int total = 0;
        for (var entry : entries) {
            if (entry.type == EntityType.ZOMBIE) return true;
            total += entry.getWeight().asInt();
        }
        return random.nextInt(total + 100) < total;
    }

    // Estimate the local zombie weight after the other modifiers have run. Offworld
    // biomes normally have no zombies, so use the vanilla plains baseline there.
    static int weight(int zombies, boolean elite) {
        return Math.max(1, Math.round((zombies > 0 ? zombies : 100) / (elite ? 20f : 10f)));
    }

    record Spawns() implements BiomeModifier {
        @Override public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
            if (phase != Phase.AFTER_EVERYTHING || !biome.is(HABITATS)) return;
            var monsters = builder.getMobSpawnSettings().getSpawner(MobCategory.MONSTER);
            int zombies = monsters.stream().filter(s -> s.type == EntityType.ZOMBIE).mapToInt(s -> s.getWeight().asInt()).sum();
            for (var type : List.of(REGULAR, ELITE)) {
                monsters.add(new MobSpawnSettings.SpawnerData(type.get(), weight(zombies, type == ELITE), 1, 1));
            }
        }
        @Override public MapCodec<? extends BiomeModifier> codec() { return SPAWNS.get(); }
    }

    // A single roll: 75% nothing, 15% one, 7% two, 3% three.
    static int emeralds(int roll) { return roll < 3 ? 3 : roll < 10 ? 2 : roll < 25 ? 1 : 0; }

    @SubscribeEvent public static void nightLoot(LivingDropsEvent event) {
        var mob = event.getEntity();
        if (!(mob.level() instanceof ServerLevel level) || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)
                || !mob.getType().is(NIGHT_MOBS) || mob instanceof StarRaider) return;
        int count = emeralds(mob.getRandom().nextInt(100));
        if (count > 0) event.getDrops().add(new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(),
                new ItemStack(Items.EMERALD, count)));
    }
}
