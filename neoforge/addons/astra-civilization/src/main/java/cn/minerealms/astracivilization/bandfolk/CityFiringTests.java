package cn.minerealms.astracivilization.bandfolk;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.server.level.ServerPlayer;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class CityFiringTests {
    private static FakePlayer shooter(ServerLevel level, BlockPos at) {
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CityArcher"));
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(at, 0, -80);
        return player;
    }

    private static ServerPlayer vehicleShooter(ServerLevel level, BlockPos at) {
        var player = new BandTestPlayer(level, new GameProfile(UUID.randomUUID(), "CityDriver"));
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(at, 0, -80);
        return player;
    }

    @GameTest(template = "hand_meadow", batch = "city_gunfire")
    public static void cityShotsAreLocalAndRequireDischarge(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var origin = chunk.getBlockAt(8, 225, 8);
        var data = VillageTerritories.get(level);
        var town = data.register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(java.util.List.of(BoundingBox.fromCorners(origin.offset(-5, -1, -5), origin.offset(5, 6, 5))));
        var other = new ChunkPos(origin.east(48)).toLong();
        var neighbor = data.register(other, Set.of(other));
        var archer = shooter(level, origin);
        var passerby = shooter(level, origin.east());
        var bow = new ItemStack(Items.BOW);
        archer.setItemInHand(InteractionHand.MAIN_HAND, bow);
        bow.releaseUsing(level, archer, bow.getUseDuration(archer) - 20);
        archer.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 3));
        bow.releaseUsing(level, archer, bow.getUseDuration(archer) - 1);
        var arrow = new Arrow(level, archer, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(arrow, level, true));
        level.addFreshEntity(new Snowball(level, archer));
        level.addFreshEntity(new FireworkRocketEntity(level, archer, archer.getX(), archer.getY(), archer.getZ(),
                new ItemStack(Items.FIREWORK_ROCKET)));
        var guard = EntityType.VILLAGER.create(level);
        guard.moveTo(origin, 0, 0);
        level.addFreshEntity(new Arrow(level, guard, new ItemStack(Items.ARROW), new ItemStack(Items.BOW)));
        test.assertTrue(town.wanted.isEmpty(), "No ammo, short draw, reload, snowball, handheld firework or guard shot raised an alarm");

        archer.moveTo(origin.below(40), 0, -90);
        bow.releaseUsing(level, archer, bow.getUseDuration(archer) - 20);
        var outside = shooter(level, origin.east(24));
        var incoming = new Arrow(level, outside, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        incoming.moveTo(origin, 0, 0);
        level.addFreshEntity(incoming);
        test.assertTrue(town.wanted.isEmpty(), "A shot from the mine or beyond the wall triggered city law");
        archer.moveTo(origin, 0, -90);
        bow.releaseUsing(level, archer, bow.getUseDuration(archer) - 20);
        test.assertTrue(town.wanted.keySet().equals(Set.of(archer.getUUID()))
                        && !town.wanted.containsKey(passerby.getUUID()) && neighbor.wanted.isEmpty(),
                "A missed shot must flag only the local shooter, even without a witness");
        for (var ammo : new net.minecraft.world.item.Item[]{Items.ARROW, Items.FIREWORK_ROCKET}) {
            var crossbowman = shooter(level, origin);
            var crossbow = new ItemStack(Items.CROSSBOW);
            crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStack(ammo)));
            crossbowman.setItemInHand(InteractionHand.MAIN_HAND, crossbow);
            crossbow.use(level, crossbowman, InteractionHand.MAIN_HAND);
            test.assertTrue(town.wanted.containsKey(crossbowman.getUUID()), "Missed crossbow shot " + ammo);
        }

        // Bandfolk must also run standalone.
        BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("immersiveastra:solar_fire_laser")).ifPresent(item -> {
            var laser = new ItemStack(item);
            passerby.setItemInHand(InteractionHand.OFF_HAND, laser);
            laser.use(level, passerby, InteractionHand.OFF_HAND);
            test.assertTrue(!town.wanted.containsKey(passerby.getUUID()), "Empty laser raised an alarm");
            NeoCivilCompat.edit(laser, tag -> tag.putInt("SolarCharge", 1));
            laser.use(level, passerby, InteractionHand.OFF_HAND);
            test.assertTrue(town.wanted.containsKey(passerby.getUUID()) && neighbor.wanted.isEmpty(),
                    "Offhand laser missed the city alarm");
        });
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "city_mounts")
    public static void mountedShotsAndAirspace(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var origin = chunk.getBlockAt(8, 180, 8);
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(java.util.List.of(BoundingBox.fromCorners(origin.offset(-5,-1,-5), origin.offset(5,6,5))));
        var shot = net.minecraft.world.level.gameevent.GameEvent.PROJECTILE_SHOOT;
        for (String name : List.of("space_fighter", "space_bomber", "anti_air_gun", "ground_machine_gun",
                "armored_vehicle", "spring_tank")) {
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("immersiveastra:" + name));
            // The civilization module also runs without the aerospace module.
            if (type.isEmpty()) continue;
            var craft = type.get().create(level);
            var at = name.startsWith("space_") ? origin.above(55) : origin;
            var p = vehicleShooter(level, at.east(25));
            craft.moveTo(at.east(25),0,0);
            level.addFreshEntity(craft);
            test.assertTrue(p.startRiding(craft), "Cannot mount " + name);
            level.gameEvent(shot,p.position(),net.minecraft.world.level.gameevent.GameEvent.Context.of(p));
            test.assertTrue(!town.wanted.containsKey(p.getUUID()), "Out-of-town gunfire alarm");
            craft.moveTo(at,0,0);
            craft.positionRider(p);
            test.assertTrue(!town.wanted.containsKey(p.getUUID()), "Mount alone triggered city alarm");
            level.gameEvent(shot,p.position(),net.minecraft.world.level.gameevent.GameEvent.Context.of(p));
            test.assertTrue(town.wanted.containsKey(p.getUUID()), "Unreported gunfire from " + name);
            p.stopRiding();
            craft.discard();
        }
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "city_bomber")
    public static void bomberReleaseColumn(GameTestHelper test) {
        var level = test.getLevel();
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("immersiveastra:space_bomber"));
        if (type.isEmpty()) {
            test.succeed();
            return;
        }
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var at = chunk.getBlockAt(8, 180, 8);
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(BoundingBox.fromCorners(at.offset(-4, -1, -4), at.offset(4, 5, 4))));
        var edge = at.east(6).atY(990);
        var craft = type.get().create(level);
        var pilot = vehicleShooter(level, edge);
        craft.moveTo(edge.getX() + .95, edge.getY(), edge.getZ() + .5, -90, 0);
        test.assertTrue(level.addFreshEntity(craft) && pilot.startRiding(craft), "Cannot board bomber");
        try {
            craft.positionRider(pilot);
            test.assertTrue(!town.contains(pilot.blockPosition()) && town.contains(craft.blockPosition()),
                    "Expected cockpit beyond the town limit but bomb bay over the town");
            test.assertTrue(!town.wanted.containsKey(pilot.getUUID()), "Flying overhead raised an alarm");
            var event = net.minecraft.world.level.gameevent.GameEvent.PROJECTILE_SHOOT;
            level.gameEvent(event, pilot.position(), net.minecraft.world.level.gameevent.GameEvent.Context.of(pilot));
            test.assertTrue(town.wanted.containsKey(pilot.getUUID()), "Bomb bay over the wall missed the alarm");
        } finally {
            craft.discard();
        }
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "city_armor")
    public static void armoredDriversAreWantedLocally(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var origin = chunk.getBlockAt(8, 205, 8);
        var data = VillageTerritories.get(level);
        var town = data.register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(List.of(BoundingBox.fromCorners(origin.offset(-5,-1,-5), origin.offset(5,6,5))));
        var other = new ChunkPos(origin.east(48)).toLong();
        var neighbor = data.register(other, Set.of(other));
        for (String name : List.of("armored_vehicle", "spring_tank")) {
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("immersiveastra:" + name));
            if (type.isEmpty()) continue;
            var craft = type.get().create(level);
            var driver = vehicleShooter(level, origin.east(25));
            var bystander = vehicleShooter(level, origin.east(3));
            craft.moveTo(origin.east(25), 0, 0);
            level.addFreshEntity(craft);
            try {
                test.assertTrue(driver.startRiding(craft), "Cannot enter " + name);
                VillageRules.observeArmoredDriver(driver);
                test.assertTrue(!town.wanted.containsKey(driver.getUUID()), "Alarm outside city");
                craft.moveTo(origin, 0, 0);
                craft.positionRider(driver);
                driver.tickCount = 5;
                VillageRules.playerTick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(driver));
                test.assertTrue(town.wanted.getOrDefault(driver.getUUID(), 0L) > level.getGameTime()
                        && !neighbor.wanted.containsKey(driver.getUUID()), "Missing or nonlocal driver alarm");
                driver.stopRiding();
                town.wanted.remove(driver.getUUID());
                VillageRules.observeArmoredDriver(driver);
                VillageRules.observeArmoredDriver(bystander);
                test.assertTrue(!town.wanted.containsKey(driver.getUUID()) && !town.wanted.containsKey(bystander.getUUID()),
                        "Parked vehicle or bystander triggered an alarm");
            } finally {
                driver.discard();
                bystander.discard();
                craft.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "hand_meadow", batch = "city_optional_guns")
    public static void optionalGunsRequirePower(GameTestHelper test) {
        var level = test.getLevel();
        var chunk = new ChunkPos(test.absolutePos(BlockPos.ZERO));
        var origin = chunk.getBlockAt(8, 265, 8);
        var town = VillageTerritories.get(level).register(chunk.toLong(), Set.of(chunk.toLong()));
        town.rememberFootprint(java.util.List.of(BoundingBox.fromCorners(origin.offset(-5, -2, -5), origin.offset(5, 7, 5))));
        for (var id : new String[]{"mrarmory:rivet", "botania:mana_gun"}) {
            var item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id));
            if (item.isEmpty()) continue;
            var player = shooter(level, origin);
            var gun = new ItemStack(item.get());
            player.moveTo(origin, 0, 0);
            player.setItemInHand(InteractionHand.MAIN_HAND, gun);
            var mob = EntityType.HUSK.create(level);
            mob.moveTo(origin.south(4), 0, 0);
            mob.setNoAi(true);
            level.addFreshEntity(mob);
            try {
                gun.use(level, player, InteractionHand.MAIN_HAND);
                test.assertTrue(!town.wanted.containsKey(player.getUUID()), "Empty gun raised alarm " + id);
                if (id.equals("botania:mana_gun")) {
                    var tablet = new ItemStack(BuiltInRegistries.ITEM.getOptional(
                            ResourceLocation.parse("botania:mana_tablet")).orElseThrow());
                    NeoCivilCompat.edit(tablet, tag -> tag.putInt("mana", 100000));
                    player.getInventory().setItem(2, tablet);
                    player.getCooldowns().removeCooldown(item.get());
                } else {
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().instabuild = true;
                }
                gun.use(level, player, InteractionHand.MAIN_HAND);
                test.assertTrue(town.wanted.containsKey(player.getUUID()), "No alarm on successful shot " + id);
            } finally {
                mob.discard();
            }
        }
        test.succeed();
    }
}
