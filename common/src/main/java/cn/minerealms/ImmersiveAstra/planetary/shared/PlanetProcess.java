package cn.minerealms.ImmersiveAstra.planetary.shared;

import java.util.ArrayList;
import java.util.List;
import static cn.minerealms.ImmersiveAstra.planetary.shared.SurveySite.*;

/**
 * The two GT versions consume the same bill of materials. Bare names identify IA items,
 * qualified names are registry lookups, @ names are resolved through the GT API.
 */
public record PlanetProcess(String path, int tier, int ticks, Machine machine, String output, int amount,
                            String research, String catalyst, int circuit, List<Input> inputs, List<Input> fluids,
                            Input byproduct, Input recoveredFluid) {
    public enum Machine { ASSEMBLER, LINE, MIXER, COMPRESSOR, CENTRIFUGE }
    public record Input(String name, int count) {}
    public static final String UNKNOWN="immersiveastra:barnard_c_unknown_liquid";

    private static final class Job {
        final String path, output;
        final Machine machine;
        final int tier, amount, ticks;
        final List<Input> parts=new ArrayList<>(), liquids=new ArrayList<>();
        String scan="", fixture="";
        int selector;
        Input byproduct, recoveredFluid;
        Job(String path,int tier,Machine machine,int ticks,String output,int amount) {
            this.path=path; this.tier=tier; this.machine=machine; this.ticks=ticks; this.output=output; this.amount=amount;
        }
        Job in(String name,int count) { parts.add(new Input(name,count)); return this; }
        Job fluid(String name,int count) { liquids.add(new Input(name,count)); return this; }
        Job byproduct(String name,int count) { byproduct=new Input(name,count); return this; }
        Job recover(String name,int count) { recoveredFluid=new Input(name,count); return this; }
        Job scan(String item) { if (machine==Machine.LINE) scan=item; return this; }
        Job fixture(String item) { fixture=item; return this; }
        Job circuit(int n) { selector=n; return this; }
        void add(List<PlanetProcess> jobs) {
            jobs.add(new PlanetProcess(path,tier,ticks,machine,output,amount,scan,fixture,selector,
                    List.copyOf(parts),List.copyOf(liquids),byproduct,recoveredFluid));
        }
    }

    private static Job make(SurveySite s,int part,int count,String name,int ticks) {
        return new Job(s.id+"/"+name,s.tier,s.tier>=6?Machine.LINE:Machine.ASSEMBLER,ticks,s.part(part),count);
    }

    private static String processFluid(SurveySite s) {
        return switch (s) {
            case LUNA -> "helium_3";
            case MARS, CERES, EUROPA -> "water";
            case BELT -> "argon";
            case VENUS -> "sulfuric_acid";
            case MERCURY -> "mercury";
            case PROXIMA -> "helium";
            case JUPITER -> "hydrogen";
            case IO -> "sulfur_dioxide";
            case GANYMEDE -> "argon";
            case RINGS -> "distilled_water";
            case ENCELADUS -> "ammonia";
            case TITAN -> "ethane";
            case PLUTO -> "nitrogen";
            case BARNARD -> UNKNOWN;
        };
    }

    private static String workingPart(SurveySite s) {
        return switch (s) {
            case LUNA -> "minecraft:glass_pane";
            case MARS -> "minecraft:clay_ball";
            case BELT -> "minecraft:iron_ingot";
            case VENUS -> MARS.part(9);
            case MERCURY -> "vacuum_baffle";
            case PROXIMA -> "minecraft:glow_berries";
            case CERES -> "pressure_laminate";
            case JUPITER -> CERES.part(9);
            case IO -> "cryogenic_manifold";
            case EUROPA -> CERES.part(9);
            case GANYMEDE -> BELT.part(9);
            case RINGS -> JUPITER.part(9);
            case ENCELADUS -> EUROPA.part(9);
            case TITAN -> IO.part(9);
            case PLUTO -> TITAN.part(9);
            case BARNARD -> PLUTO.part(9);
        };
    }

    private static void local(List<PlanetProcess> jobs,SurveySite s) {
        for (String rock : s.sourceRocks) {
            new Job(s.id+"/crush_"+rock,4,Machine.COMPRESSOR,120,s.part(1),4)
                    .in("gcyr:"+rock,4).add(jobs);
        }
        if (s==BELT) {
            new Job("asteroid_belt/crust",5,Machine.MIXER,120,s.part(1),4)
                    .in("carbon_crust",2).in("meteoric_iron",2).add(jobs);
        }
        if (s==JUPITER) {
            make(s,1,8,"truss",600).scan(CERES.part(9)).in("orbital_load_ring",1)
                    .in("pressure_laminate",4).in("@plate",6).in("@circuit",1)
                    .fluid("solder",288).add(jobs);
        }
        // This also supplies old chunks, thin surface deposits and the two orbital sites.
        new Job(s.id+"/strata",s.tier,Machine.MIXER,180,s.part(2),2)
                .in(s.part(1),2).fluid("drilling",125).circuit(21).add(jobs);
        new Job(s.id+"/masonry",4,Machine.ASSEMBLER,60,s.part(3),4)
                .in(s.part(1),2).in(s.part(2),1).circuit(11).add(jobs);
        make(s,4,4,"liner",240).scan(s.part(3)).in(s.part(3),4).in("pressure_laminate",1)
                .in("@plate",2).in("minecraft:glass",2).fluid("polymer",144).add(jobs);
        make(s,5,1,"field_head",460).scan(s.part(4)).in(s.part(4),2).in("@motor",2)
                .in("@circuit",2).in("@plate",4).fluid("solder",288).add(jobs);
        make(s,6,1,"field_return",480).scan(s.part(5)).in(s.part(4),2).in("@sensor",1)
                .in("@circuit",2).in("pressure_laminate",2).fluid("solder",288).add(jobs);
        make(s,7,8,"sampling_kits",200).scan(s.part(1)).in(s.part(1),2).in("minecraft:glass_pane",4)
                .in("@plate",1).in("minecraft:redstone",2).fluid("polymer",72).add(jobs);

        // The first sample comes from a field station. Batch operation needs its calibration.
        new Job(s.id+"/repeat_sample",s.tier,Machine.ASSEMBLER,200,s.part(8),4)
                .fixture(s.part(10)).in(s.part(7),4).in(s.part(2),4).fluid("drilling",250).add(jobs);
        make(s,9,2,"refine",360).scan(s.part(8)).in(s.part(8),2).in(workingPart(s),1)
                .in("@plate",2).in("minecraft:quartz",2).fluid(processFluid(s),250).add(jobs);
        make(s,10,1,"calibrate",600).scan(s.part(9)).in(s.part(9),2).in(s.part(8),1)
                .in("@sensor",1).in("@circuit",2).fluid("solder",144).add(jobs);
    }

    private static void specials(List<PlanetProcess> jobs, boolean biofilm) {
        new Job("uv/krypton_drive",8,Machine.LINE,3200,"krypton_drive",1).scan("helium_drive")
                .in("helium_drive",1).in("guidance_carriage",2).in(JUPITER.part(10),1)
                .in(GANYMEDE.part(9),2).in("@motor",4).in("@circuit",8).in("@plate",16)
                .fluid("solder",4608).fluid("lubricant",4000).add(jobs);
        new Job("uv/krypton_cell",8,Machine.LINE,320,"krypton_cell",4).scan("helium_cell")
                .in("pressure_laminate",4).in(CERES.part(9),2).in("@plate",2).in("cryogenic_manifold",1)
                .fluid("krypton",2000).fluid("polymer",288).add(jobs);
        // Each alternate recipe keeps the original tier and field sample requirement.
        make(MARS,9,3,"optical_sort",300).in(MARS.part(8),2).in(LUNA.part(10),1)
                .in("@plate",2).in("minecraft:clay_ball",2).fluid("water",250).add(jobs);
        make(MARS,9,3,"storm_ceramic",300).in(MARS.part(8),2).in("storm_dust",4)
                .in("@plate",2).in("minecraft:clay_ball",2).fluid("water",250).add(jobs);
        new Job("mars/filter_cartridge",5,Machine.ASSEMBLER,160,"dust_filter",8)
                .in(MARS.part(9),1).in("storm_dust",4).in("minecraft:paper",2)
                .fluid("polymer",144).add(jobs);
        make(MERCURY,9,4,"prism_sort",400).scan(MERCURY.part(8)).in(MERCURY.part(8),2)
                .in("mercury_prism_grit",4).in(LUNA.part(10),1).in("vacuum_baffle",1)
                .in("@plate",2).fluid("mercury",250).add(jobs);
        make(VENUS,9,4,"thermal_recovery",440).scan(MERCURY.part(10)).in(VENUS.part(8),2)
                .in(MARS.part(9),1).in(MERCURY.part(10),1).in("@plate",2).fluid("sulfuric_acid",250).add(jobs);
        new Job("luv/heat_exchanger",6,Machine.LINE,840,"cryogenic_manifold",4)
                .scan(VENUS.part(10)).in(VENUS.part(9),2).in(MERCURY.part(9),2)
                .in("vacuum_baffle",2).in("@pump",2).in("@plate",4)
                .fluid("solder",576).fluid("polymer",576).add(jobs);
        new Job("luv/thermal_panels",6,Machine.LINE,640,"orbital_thermal_panel",8)
                .scan(VENUS.part(10)).in("pressure_laminate",2).in(VENUS.part(9),2)
                .in(MERCURY.part(9),2).in("@plate",2).fluid("solder",288).add(jobs);
        new Job("zpm/load_rings",7,Machine.LINE,720,"orbital_load_ring",4)
                .scan(GANYMEDE.part(9)).in("pressure_laminate",2).in(GANYMEDE.part(9),1)
                .in(BELT.part(9),2).in("@plate",4).fluid("solder",576).add(jobs);

        // Wash the collector mesh with fresh water, then separate the trapped coolant.
        new Job("saturn_rings/ice_wash",8,Machine.CENTRIFUGE,360,"coolant_pack",4)
                .fixture(JUPITER.part(9)).in(RINGS.part(9),1).fluid("water",4000)
                .byproduct(RINGS.part(8),1).add(jobs);
        new Job("enceladus/coolant_recovery",8,Machine.CENTRIFUGE,480,CERES.part(9),1)
                .in(ENCELADUS.part(9),1).in(RINGS.part(8),1).fluid("krypton",1000)
                .byproduct(ENCELADUS.part(8),1).recover("krypton",900).add(jobs);

        make(PROXIMA,9,4,"pollinated_weave",400).scan(PROXIMA.part(8)).in(PROXIMA.part(8),2)
                .in("proxima_dusk_berry",2).in("proxima_frost_cap",2).in("@plate",2)
                .in("minecraft:quartz",2).fluid("helium",250).add(jobs);
        new Job("barnarda_c/selective_filter",8,Machine.ASSEMBLER,360,"dust_filter",16)
                .in(PROXIMA.part(9),2).in(BARNARD.part(9),1).in(BARNARD.part(10),1)
                .fluid("polymer",144).add(jobs);

        make(IO,9,4,"gtca_heat",320).scan(IO.part(2)).in(IO.part(8),2)
                .in("gtca:inconel718_casing",1).in("cryogenic_manifold",1).in("@plate",2)
                .fluid("sulfur_dioxide",250).add(jobs);
        make(GANYMEDE,9,4,"gtnn_shield",320).scan(GANYMEDE.part(2)).in(GANYMEDE.part(8),2)
                .in("gtnn:radiation_proof_machine_casing",1).in(BELT.part(9),1).in("@plate",2)
                .fluid("argon",250).add(jobs);
        make(VENUS,9,3,"gtnn_filter",320).scan(VENUS.part(2)).in(VENUS.part(8),2)
                .in("gtnn:advanced_filter_casing",1).in(MARS.part(9),1).in("@plate",2)
                .fluid("sulfuric_acid",250).add(jobs);
        make(CERES,9,4,"gtca_seal",320).scan(CERES.part(2)).in(CERES.part(8),2)
                .in("@gtca_plate",2).in("pressure_laminate",1).in("@plate",2).fluid("water",250).add(jobs);
        // Some Pollution releases only ship primitive_meat and sterile_slate_blank.
        // Select one complete set at registration; do not offer a conversion between the two.
        String carrier=biofilm ? "pollution:living_magic_biofilm" : "pollution:primitive_meat";
        make(PROXIMA,9,4,"moonlight_weave",400).scan(PROXIMA.part(2)).in(PROXIMA.part(8),2)
                .in(carrier,biofilm?1:2).in("minecraft:glow_berries",2).in("@plate",1)
                .fluid("pollution:moonlight_resin",144).add(jobs);
        make(BARNARD,9,4,"magic_membrane",640).scan(BARNARD.part(2)).in(BARNARD.part(8),2)
                .in(carrier,biofilm?2:4).in(PLUTO.part(9),1).in("@plate",2)
                .fluid(UNKNOWN,250).fluid("pollution:impuremana",144).add(jobs);
        var returnBatch=new Job(biofilm?"uv/resonant_biofilm":"uv/resonant_carrier",8,Machine.LINE,1100,carrier,4)
                .scan(BARNARD.part(10)).in(BARNARD.part(10),1).in(PROXIMA.part(9),2)
                .in(carrier,1).in("@circuit",2)
                .fluid(UNKNOWN,500).fluid("pollution:moonlight_resin",288);
        if (!biofilm) returnBatch.in("pollution:sterile_slate_blank",1);
        returnBatch.add(jobs);
    }

    public static List<PlanetProcess> all(boolean biofilm) {
        var jobs=new ArrayList<PlanetProcess>();
        for (var site:SurveySite.values()) local(jobs,site);
        specials(jobs,biofilm);
        return List.copyOf(jobs);
    }
}
