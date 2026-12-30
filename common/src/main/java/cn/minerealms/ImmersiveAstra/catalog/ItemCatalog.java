package cn.minerealms.ImmersiveAstra.catalog;

import cn.minerealms.ImmersiveAstra.planetary.PlanetSeries;
import cn.minerealms.ImmersiveAstra.station.StationBayId;
import cn.minerealms.ImmersiveAstra.station.StationMaterials;
import java.util.*;
import java.util.function.Predicate;
import static cn.minerealms.ImmersiveAstra.catalog.CatalogPage.*;
import static cn.minerealms.ImmersiveAstra.catalog.ItemCatalog.Requires.*;

/**
 * Stable IDs in player-facing order. A missing registration is skipped at runtime
 * and checked against the loader's contract by the registry audit.
 */
public final class ItemCatalog {
    private ItemCatalog() {}

    public static final String MOD_ID = "immersiveastra";
    public static final Set<String> LEGACY = Set.of("example_item", "example_block", "s0_floor");

    public enum Requires {
        BASE, INDUSTRIAL("gtceu"), PLANETS("gcyr"), AE("ae2", "gtceu"),
        THAUM("gtceu", "thaumcraft"), ASTRAL("gtceu", "astralsorcery"),
        ALFHEIM("gtceu", "thaumcraft", "astralsorcery", "botania", "pollution");

        private final List<String> mods;
        Requires(String... mods) { this.mods = List.of(mods); }
        public boolean met(Predicate<String> loaded) {
            for (String mod : mods) if (!loaded.test(mod)) return false;
            return true;
        }
    }

    public record Entry(CatalogPage page, String id, Requires requires) {}

    private static final Map<String, Entry> BY_ID = create();

    public static Collection<Entry> entries() { return BY_ID.values(); }
    public static Entry find(String id) { return BY_ID.get(id); }

    private static Map<String, Entry> create() {
        var index = new LinkedHashMap<String, Entry>();
        var launch = new Group(LAUNCH, index);
        launch.add("""
                launch_vehicle_kit launch_complex hv_test_stand
                proto_launch_pad gt_proto_launch_pad hv_p01_engine hv_p01_tank hv_p01_avionics hv_p01_recovery hv_p01_kit hv_p01_fueled
                light_launch_pad gt_light_launch_pad hv_l10_stage1 hv_l10_stage2 hv_l10_payload hv_l10_kit hv_l10_fueled
                medium_launch_pad gt_medium_launch_pad c20_stage1 c20_stage2 c20_capsule c20_service c20_escape c20_kit c20_fueled
                heavy_launch_pad gt_heavy_launch_pad h40_stage1 h40_stage2 h40_capsule h40_kit h40_fueled
                return_dock c20_recovered_capsule heavy_return_dock h40_recovered_capsule
                hv_seal hv_tank_panel hv_life_support hv_thermal_shield
                hv_ground_article hv_ground_certificate hv_flight_data hv_guidance_data hv_orbital_data
                hv_thermal_sample hv_vacuum_certificate hv_crew_certificate
                """);
        launch.add(PLANETS, "lunar_transfer_stage lunar_lander lunar_lander_fueled");
        launch.add(INDUSTRIAL, """
                rcs_chemical rcs_electric fission_engine_mk1 fission_engine_mk2 fission_cartridge
                fusion_engine_mk1 fusion_engine_mk2 fusion_cartridge warp_engine warp_cell spent_cartridge
                drive_nozzle_liner cryogenic_flow_manifold magnetic_confinement_coil expandable_radiator
                warp_field_ring drive_cartridge_shell
                """);
        launch.add(THAUM, """
                thaumic_injector thaumic_propellant_bucket thaumic_engine_ev hv_l10_thaumic_ev_fueled
                thaumic_engine_iv hv_l10_thaumic_iv_fueled
                """);
        launch.add(ASTRAL, """
                starlight_focus starlight_propellant_bucket starlight_engine_ev hv_l10_starlight_ev_fueled
                starlight_engine_iv hv_l10_starlight_iv_fueled
                """);
        launch.add(ALFHEIM, "alfheim_navigator alfheim_skiff alfheim_charge");

        var station = new Group(STATION, index);
        station.add("station_respawn_anchor");
        station.add("s0_orbital_command_core s0_station_core_item s0_station_kit s0_station_frame");
        station.add(StationMaterials.CORE, StationMaterials.STRUCTURAL_PACK, StationMaterials.LAMINATED_MATRIX,
                StationMaterials.PRECISION_FEED);
        station.add("""
                cabin_core station_diagnostic station_node_kit station_cargo_kit upper_deck_kit lower_deck_kit
                s0_casing s0_solar_base s0_rib s0_thermal s0_shield s0_mli_blanket s0_window s0_pressure_bulkhead s0_lunar_collar
                airlock_controller airlock_frame station_light_panel station_light_industrial station_light_deck
                station_light_strip_2 station_light_strip_3 station_light_strip_4 lighting_dimmer
                station_terminal station_terminal_1 station_terminal_2 station_terminal_3 station_terminal_4 station_terminal_5 station_terminal_6
                hab_chair hab_table hab_locker hab_sink hab_galley hab_meal hab_divider hab_lamp hab_planter
                hab_lab_bench hab_terminal hab_crate hab_switch hab_ladder
                hv_pv_cell hv_pv_string hv_photovoltaic_panel hv_photovoltaic_station station_power_coupler station_radiator
                space_heater gravity_generator space_heater_ev gravity_generator_ev space_heater_iv gravity_generator_iv
                space_heater_luv gravity_generator_luv gravity_chip gravity_adjustment_module
                field_control_matrix superconducting_phase_array cryogenic_thermal_bus repair_drone hull_patch
                pressure_laminate vacuum_baffle cryogenic_manifold linear_drive guidance_carriage orbital_load_ring
                orbital_thermal_panel orbital_refined_alloy vacuum_brazed_blank orbital_berth_guide
                """);
        for (var bay : StationBayId.values()) station.add(INDUSTRIAL, bay.id, bay.controllerId(true));
        station.add(ASTRAL, "orbital_observatory orbital_star_cell orbital_starlight_observatory orbital_spectrum spectrum_interferometer");
        station.add(THAUM, """
                orbital_essentia_lab condensed_astral_essentia orbital_thermoregulator
                rift_stabilizer orbital_rift_gate orbital_rift_reagent orbital_rift_echo
                """);

        var ships = new Group(VESSELS, index);
        ships.add("vessel_helm vessel_base vessel_mate docking_collar vessel_arm_base vessel_drive");
        ships.add("vessel_rcs vessel_electric_rcs vessel_plasma_rcs");
        for (int tier = 1; tier <= 5; tier++) {
            ships.add(INDUSTRIAL, "vessel_dock_mk" + tier, "vessel_core_mk" + tier);
            ships.add("vessel_frame_mk" + tier, "vessel_shell_mk" + tier, "vessel_cargo_module_mk" + tier,
                    "vessel_small_engine_mk" + tier, "vessel_engine_mk" + tier);
        }
        ships.add("orbital_drive_bay orbital_assembly_rack orbital_launch_port orbital_dry_dock vessel_spent_pair");

        var logistics = new Group(LOGISTICS, index);
        logistics.add(INDUSTRIAL, "mission_control");
        logistics.add("""
                hv_telemetry_station telemetry_center telemetry_core telemetry_shell telemetry_frame
                telemetry_glass telemetry_light telemetry_desk telemetry_wall_display telemetry_rack telemetry_panel
                telemetry_local_computer telemetry_pad telemetry_pointer whiteboard digital_whiteboard
                telemetry_processor_iv telemetry_processor_luv telemetry_processor_zpm telemetry_processor_uv telemetry_processor_uhv
                workflow_flight workflow_logistics workflow_signals workflow_linker workflow_signal_port
                signal_network_inspector signal_wire_coil signal_wire_relay signal_radio_relay pipe_signal_meter pipe_signal_gate
                freight_console freight_dispatch_bus freight_receiving_bus freight_linker freight_signal_processor
                freight_signal_relay
                """);
        logistics.add(AE, "freight_me_bridge");
        logistics.add(INDUSTRIAL, """
                iv_station_custody_item_input iv_station_custody_item_output luv_station_custody_item_input
                luv_station_custody_item_output luv_station_custody_fluid_input zpm_station_custody_item_input zpm_station_custody_item_output
                space_elevator_ground_terminal space_elevator_orbit_terminal elevator_cabin_panel
                orbital_mount orbital_calibrated_rail orbital_microgravity_substrate
                elevator_orbital_assembler elevator_orbital_extractor elevator_orbital_miner
                warp_field_generator warp_coil warp_pillar warp_cooler warp_node
                phase_substrate magnetic_shield_pack raw_field_core phase_cartridge
                field_seal_thaumcraft field_seal_astralsorcery field_seal_botania
                field_seal_pollution field_seal_gtca field_seal_gtnn
                heavy_space_elevator_ground_terminal heavy_space_elevator_orbit_terminal heavy_elevator_rail_laminate
                heavy_elevator_drive_mk_1 heavy_elevator_drive_mk_2 heavy_elevator_drive_mk_3 heavy_elevator_drive_mk_4
                heavy_elevator_orbital_assembler heavy_elevator_orbital_extractor heavy_elevator_orbital_miner
                """);

        var belt = new Group(BELT, index);
        belt.add("""
                orbital_atlas belt_pack drift_rangefinder orbit_receiver argon_drive argon_cell xenon_drive xenon_cell
                helium_drive helium_cell krypton_drive krypton_cell survey_record phase_sample
                space_miner_ev space_miner_iv space_miner_luv space_miner_zpm space_miner_uv
                carbon_crust carbon_seam silicate_crust olivine_seam meteoric_iron nickel_seam
                frost_breccia ice_seam void_breccia resonant_seam
                drift_hull drift_walkway drift_array drift_beacon drift_relay
                salvage_bulkhead salvage_deck salvage_rib relay_strip relay_console survey_cache corsair_skiff transfer_pod
                belt_grid_coupler belt_recovery_winch belt_phase_probe belt_broken_array belt_radiator
                belt_transponder belt_lattice belt_air_curtain
                """);

        var rocks = new Group(GEOLOGY, index);
        rocks.add("""
                io_sinter europa_sinter ceres_sinter enceladus_sinter ganymede_sinter titan_sinter pluto_sinter barnarda_c_sinter
                sulfur_fumarole brine_fumarole ice_geyser methane_geyser
                """);
        var industry = new Group(INDUSTRY, index);
        industry.add("field_screen");
        for (var part : PlanetSeries.ALL) (part.isTerrain() ? rocks : industry).add(part.id());
        industry.add("""
                survey_canister lunar_sample lunar_data lunar_analysis_cell sealed_regolith_core lunar_mineral_concentrate
                lunar_ice_sample lunar_ilmenite_concentrate lunar_support_kit
                lunar_rock_flour martian_rock_flour sintered_regolith_binder ground_optical_glass
                etched_resonance_plate ferric_head_blank fired_ferric_head barnard_c_unknown_liquid_bucket
                environmental_service dust_filter coolant_pack maintenance_kit service_drone storm_collector storm_dust
                cyclone_separator wet_scrubber filter_press heat_exchanger backfill_pump
                alkaline_charge captured_silt saline_sludge filter_cake
                exhaust_scrubbing_tower water_reclamation_works deep_backfill_station atmospheric_regulator
                ev_process_matrix iv_process_matrix luv_process_matrix zpm_process_matrix uv_process_matrix uhv_process_matrix
                oasis_life_support district_life_support orbital_gravity_works orbital_thermal_works
                freight_packing_line sterile_culture_line biofat_turbine defense_power_plant
                vessel_main_drive_mk1 vessel_main_drive_mk2 vessel_main_drive_mk3 vessel_main_drive_mk4 vessel_main_drive_mk5
                """);

        var towns = new Group(SETTLEMENTS, index);
        towns.add(PLANETS, """
                dense_lunar_stone selenic_panel selenoglyph_tile mirror_mosaic mirror_mosaic_slab lunar_lightguide
                fluted_lunar_pillar rammed_lunar_regolith lunar_paving anorthosite_plaster lunar_vein_light cultivated_regolith
                moonshade_prism singing_lunar_shard lunar_chime lunar_harmonic_inlay lunar_glasswave
                dense_martian_rock ferric_panel kiln_brick duct_grate martian_firebrick vent_louver martian_grow_lamp
                martian_hoofprints martian_salt_marl mars_city_ledger mars_city_paver mars_city_sunstone mars_city_charter
                mars_city_frieze mars_city_pillar mars_city_channel mars_city_salt_mosaic mars_city_kiln_face mars_city_awning
                mars_city_mark mars_city_fruit_case mars_city_preserves mars_city_amphora
                optical_standard ceramic_membrane archive_chart
                """);
        towns.add("""
                venus_exchange_voucher venus_sulfur_lens venus_inscribed_plate venus_nickel_calibrator
                well_pass cracked_clapper echo_shard well_tile well_frieze well_lantern prism_glass chant_brick
                well_conduit amber_refractor nickel_halo glyph_bell echo_seal venus_flue venus_glaze_inlay
                venus_fireclay venus_iris_lamp venus_hushed_cinder venus_glaze_kiln venus_frit venus_echo_glass
                mercury_sintered_basalt mercury_pitch_bricks mercury_cermet_plate mercury_radiator mercury_heat_bus
                mercury_arc_lamp mercury_sun_dial mercury_iridescent_tile mercury_cooling_fin mercury_ore_sorter
                mercury_ceramic_ferrule mercury_prism_grit
                proxima_veilwood proxima_veilwood_planks proxima_reed_lattice proxima_pollen_lantern proxima_gloam_tile proxima_veil_fronds
                habitat_regulator habitat_greenhouse habitat_oasis habitat_district habitat_field_pylon
                terrain_road terrain_surveyor terrain_power_cell terrain_soil_mix
                sleeping_bag
                habitat_civic_berth habitat_civic_service habitat_civic_counter habitat_civic_ration habitat_civic_charter
                """);

        var kit = new Group(EXPLORATION, index);
        kit.add("""
                hv_eva_kit heat_eva_suit cold_eva_suit eva_life_support_cartridge eva_maneuver_tool
                habitat_gear_exoskeleton habitat_gear_expedition_helmet habitat_gear_monitor habitat_gear_emergency_air
                habitat_gear_pulse_defender habitat_gear_rescue_tether habitat_gear_rescue_flare
                core_sampler field_journal survey_reader eclipse_resonance_baton ferric_guard_pick lunar_echo_whistle
                venus_survey_pick venus_cave_blade venus_cave_axe venus_survey_helmet venus_well_probe
                wall_pass_device solar_energy_collector solar_fire_laser solar_fire_turret
                armored_vehicle_track armored_vehicle_hull armored_vehicle_kit spring_tank_kit
                earth_biosample salt_swarm_sample high_energy_biofat magic_sulfur bottled_magic_sulfur
                crystal_bug_crystal cloning_cell_sample universal_repair_compound cloning_machine biofuel_generator
                dustroot_seeds dustroot silvermoss_spores silvermoss martian_hydroponic_bed martian_lantern_seeds
                martian_lantern_fruit martian_salt_tuber martian_tuber_slices martian_baked_tuber martian_stew martian_pita dusk_fruit_leather
                proxima_dusk_berry proxima_frost_cap proxima_seed_knot proxima_night_loaf veil_deer_night_horn
                lunar_villager_spawn_egg venus_resident_spawn_egg venus_ash_oracle_spawn_egg venus_chime_crawler_spawn_egg
                salt_swarm_spawn_egg ice_pack_beast_spawn_egg crystal_bug_spawn_egg sulfur_glider_spawn_egg mirror_moth_spawn_egg
                interstellar_banker_spawn_egg mercury_solar_clerk_spawn_egg mercury_drill_walker_spawn_egg
                mercury_scree_beetle_spawn_egg mercury_rift_spider_spawn_egg corona_jelly_spawn_egg
                """);
        // Settlement crops, the Mars exchange and the Europa/Proxima expansion currently register on Forge only.
        // CreativeInventory resolves actual holders after registration.
        towns.add("europa_tempered_glass exchange_white_bricks");
        kit.add("""
                exchange_key interstellar_trader_spawn_egg exchange_guard_spawn_egg ceres_black_marketeer_spawn_egg
                interstellar_raider_spawn_egg elite_interstellar_raider_spawn_egg interstellar_omen_potion assassin_potion
                space_fighter_kit space_bomber_kit anti_air_gun_kit ground_machine_gun_kit
                anti_air_round ground_machine_gun_round
                sulfur_cress prism_grain europan_iceleaf europa_brine_pearl europa_magic_gel europa_gravity_barrier
                europa_medusan_spawn_egg europa_medusan_leader_spawn_egg europa_giant_krill_spawn_egg europa_super_jellyfish_spawn_egg
                proxima_survey_tracker proxima_mind_controller proxima_mycelial_scepter
                proxima_ant_grower_spawn_egg proxima_ant_scout_spawn_egg proxima_ant_watch_spawn_egg proxima_ant_queen_spawn_egg
                proxima_fungal_guard_spawn_egg proxima_fungal_king_spawn_egg
                """);
        return Collections.unmodifiableMap(index);
    }

    private record Group(CatalogPage page, Map<String, Entry> index) {
        void add(String... entries) { add(BASE, entries); }
        void add(Requires dependency, String... entries) {
            for (String row : entries) for (String id : row.strip().split("\\s+")) {
                if (LEGACY.contains(id) || index.putIfAbsent(id, new Entry(page, id, dependency)) != null)
                    throw new IllegalStateException("Duplicate or legacy IA catalog entry " + id);
            }
        }
    }
}
