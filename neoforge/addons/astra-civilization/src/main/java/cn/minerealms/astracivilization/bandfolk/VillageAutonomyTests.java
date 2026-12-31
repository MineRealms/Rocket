package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;

/** Only these scenarios exercise the opt-in rules for autonomous villagers.
 * Batch teardown runs on failed and timed-out tests as well as successful ones. */
@GameTestHolder(Bandfolk.ID)
public final class VillageAutonomyTests {
    private static Boolean prior;

    private static void enable(ServerLevel level) {
        // "/test run" never calls @AfterBatch, so a single-test rerun finds the earlier setup in place.
        if (prior == null) prior = BandConfig.get().legacyVillageAutonomy;
        BandConfig.get().legacyVillageAutonomy = true;
    }

    private static void restore(ServerLevel level) {
        if (prior == null) throw new IllegalStateException("Missing village autonomy setup");
        BandConfig.get().legacyVillageAutonomy = prior;
        prior = null;
    }

    @BeforeBatch(batch = "gt_public") public static void publicWorkshop(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "gt_public") public static void endPublicWorkshop(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_melee_watch") public static void meleeWatch(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_melee_watch") public static void endMeleeWatch(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_collect_and_support") public static void collectAndSupport(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_collect_and_support") public static void endCollectAndSupport(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_village_meal") public static void villageMeal(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_village_meal") public static void endVillageMeal(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_group_defense") public static void groupDefense(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_group_defense") public static void endGroupDefense(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_cover_bow") public static void coverBow(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_cover_bow") public static void endCoverBow(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_gather_return") public static void gatherReturn(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_gather_return") public static void endGatherReturn(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_shared_sorting") public static void sharedSorting(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_shared_sorting") public static void endSharedSorting(ServerLevel level) { restore(level); }


    @BeforeBatch(batch = "bandfolk_infinite_arrows") public static void infiniteArrows(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_infinite_arrows") public static void endInfiniteArrows(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_food_recovery") public static void foodRecovery(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_food_recovery") public static void endFoodRecovery(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "rebel_ambush") public static void rebelAmbush(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "rebel_ambush") public static void endRebelAmbush(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_hired_trample") public static void hiredTrample(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_hired_trample") public static void endHiredTrample(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_reachable_footing") public static void reachableFooting(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_reachable_footing") public static void endReachableFooting(ServerLevel level) { restore(level); }

    @BeforeBatch(batch = "bandfolk_terrain_obstruction") public static void terrainObstruction(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_terrain_obstruction") public static void endTerrainObstruction(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_terrain_work") public static void terrainWork(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_terrain_work") public static void endTerrainWork(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_pit_rescue") public static void pitRescue(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_pit_rescue") public static void endPitRescue(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_blocked_rescue") public static void blockedRescue(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_blocked_rescue") public static void endBlockedRescue(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_ram_repair") public static void ramRepair(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_ram_repair") public static void endRamRepair(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_spring_repair") public static void springRepair(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_spring_repair") public static void endSpringRepair(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_house_repair") public static void houseRepair(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_house_repair") public static void endHouseRepair(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_maintenance_crew") public static void maintenanceCrew(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_maintenance_crew") public static void endMaintenanceCrew(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_repair_parts") public static void repairParts(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_repair_parts") public static void endRepairParts(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_repair_space") public static void repairSpace(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_repair_space") public static void endRepairSpace(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_repair_priority") public static void repairPriority(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_repair_priority") public static void endRepairPriority(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wide_pit") public static void widePit(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wide_pit") public static void endWidePit(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_ledge") public static void ledge(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_ledge") public static void endLedge(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_stand_interruption") public static void standInterruption(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_stand_interruption") public static void endStandInterruption(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_roof_fuse") public static void roofFuse(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_roof_fuse") public static void endRoofFuse(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_roof_reload") public static void roofReload(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_roof_reload") public static void endRoofReload(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_roof_over_gap") public static void roofOverGap(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_roof_over_gap") public static void endRoofOverGap(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_opening_mid_jump") public static void openingMidJump(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_opening_mid_jump") public static void endOpeningMidJump(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_escape_redirect") public static void escapeRedirect(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_escape_redirect") public static void endEscapeRedirect(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_partial_step_exit") public static void partialStepExit(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_partial_step_exit") public static void endPartialStepExit(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "wood_roles") public static void woodRoles(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "wood_roles") public static void endWoodRoles(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "ladder_alternative") public static void ladderAlternative(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "ladder_alternative") public static void endLadderAlternative(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "wood_chain") public static void woodChain(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "wood_chain") public static void endWoodChain(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "wood_fence") public static void woodFence(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "wood_fence") public static void endWoodFence(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "wood_blast") public static void woodBlast(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "wood_blast") public static void endWoodBlast(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "wood_debris") public static void woodDebris(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "wood_debris") public static void endWoodDebris(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_snow_team") public static void workSnowTeam(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_snow_team") public static void endWorkSnowTeam(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_snow_priority") public static void workSnowPriority(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_snow_priority") public static void endWorkSnowPriority(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_snow_solo") public static void workSnowSolo(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_snow_solo") public static void endWorkSnowSolo(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_route_learning_north") public static void workRouteLearningNorth(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_route_learning_north") public static void endWorkRouteLearningNorth(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_route_learning_south") public static void workRouteLearningSouth(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_route_learning_south") public static void endWorkRouteLearningSouth(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_local_cleanup") public static void workLocalCleanup(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_local_cleanup") public static void endWorkLocalCleanup(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_split_supplies") public static void workSplitSupplies(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_split_supplies") public static void endWorkSplitSupplies(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_missing_stock") public static void workMissingStock(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_missing_stock") public static void endWorkMissingStock(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_perception") public static void workPerception(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_perception") public static void endWorkPerception(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_delivery") public static void woodDelivery(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_delivery") public static void endWoodDelivery(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_request") public static void woodRequest(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_request") public static void endWoodRequest(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_replace") public static void woodReplace(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_replace") public static void endWoodReplace(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_preempt") public static void woodPreempt(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_preempt") public static void endWoodPreempt(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "work_player_intervention") public static void workPlayerIntervention(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "work_player_intervention") public static void endWorkPlayerIntervention(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_cancel") public static void woodCancel(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_cancel") public static void endWoodCancel(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_landing") public static void woodLanding(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_landing") public static void endWoodLanding(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_stock") public static void woodStock(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_stock") public static void endWoodStock(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_wood_cost") public static void woodCost(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_wood_cost") public static void endWoodCost(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_city_sanitation") public static void citySanitation(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_city_sanitation") public static void endCitySanitation(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_population_farm") public static void populationFarm(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_population_farm") public static void endPopulationFarm(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_emergency_work") public static void emergencyWork(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_emergency_work") public static void endEmergencyWork(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_reachable_storage") public static void reachableStorage(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_reachable_storage") public static void endReachableStorage(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_loaded_village_gear") public static void loadedVillageGear(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_loaded_village_gear") public static void endLoadedVillageGear(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_posted_archer") public static void postedArcher(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_posted_archer") public static void endPostedArcher(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_raised_enemy") public static void raisedEnemy(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_raised_enemy") public static void endRaisedEnemy(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_high_archer") public static void highArcher(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_high_archer") public static void endHighArcher(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_distant_support") public static void distantSupport(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_distant_support") public static void endDistantSupport(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_elevated_firing_lane") public static void elevatedFiringLane(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_elevated_firing_lane") public static void endElevatedFiringLane(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_witness_arms") public static void witnessArms(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_witness_arms") public static void endWitnessArms(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_range_choice") public static void rangeChoice(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_range_choice") public static void endRangeChoice(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_supported_ledge") public static void supportedLedge(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_supported_ledge") public static void endSupportedLedge(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_controlled_drop") public static void controlledDrop(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_controlled_drop") public static void endControlledDrop(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_cover_dig") public static void coverDig(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_cover_dig") public static void endCoverDig(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_cover_pillar") public static void coverPillar(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_cover_pillar") public static void endCoverPillar(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_tall_pillar") public static void tallPillar(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_tall_pillar") public static void endTallPillar(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_shared_lock") public static void sharedLock(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_shared_lock") public static void endSharedLock(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_thief_defense") public static void thiefDefense(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_thief_defense") public static void endThiefDefense(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_village_alarm") public static void villageAlarm(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_village_alarm") public static void endVillageAlarm(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_potion_recovery") public static void potionRecovery(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_potion_recovery") public static void endPotionRecovery(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_arming") public static void arming(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_arming") public static void endArming(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_supplies") public static void supplies(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_supplies") public static void endSupplies(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_legacy_barrel") public static void legacyBarrel(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_legacy_barrel") public static void endLegacyBarrel(ServerLevel level) { restore(level); }
    @BeforeBatch(batch = "bandfolk_occluded_footing") public static void occludedFooting(ServerLevel level) { enable(level); }
    @AfterBatch(batch = "bandfolk_occluded_footing") public static void endOccludedFooting(ServerLevel level) { restore(level); }
}
