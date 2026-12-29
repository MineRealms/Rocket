package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.planetary.shared.PlanetProcess;
import cn.minerealms.ImmersiveAstra.planetary.shared.SurveySite;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Same output, one machine at a time, one isolated active site per factory.
 * All purchased intermediates start on hand. No overclock, parallelism, solar,
 * storms or external pollution. EU is a net debit within this boundary.
 */
public final class FactoryEconomy {
    private static final Map<String,PlanetProcess> JOBS = PlanetProcess.all(false).stream()
            .collect(Collectors.toMap(PlanetProcess::path, p -> p));
    private static final PlanetProcess SEAL = JOBS.get("ceres/refine");
    private static final PlanetProcess WASH = JOBS.get("saturn_rings/ice_wash");
    private static final PlanetProcess RECOVER = JOBS.get("enceladus/coolant_recovery");
    private static final PlanetProcess CELL = JOBS.get("uv/krypton_cell");
    private static final int BLACKOUT_TICKS = 600;

    private static void check(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }

    private static long energy(PlanetProcess job) {
        // GTValues.VA for LuV, ZPM and UV. The wrapper also checks both registration adapters.
        int eut = switch (job.tier()) {
            case 6 -> 30720;
            case 7 -> 122880;
            case 8 -> 491520;
            default -> throw new IllegalArgumentException(job.path());
        };
        return (long)eut * job.ticks();
    }

    private static final class Plant {
        final IndustrialLoad load = new IndustrialLoad();
        long ticks, eu;
        int peakStress, peakMiningDelay;
        Plant() { load.recovery = 100; }

        void run(PlanetProcess job) {
            eu += energy(job);
            int heat = Rates.heat(energy(job) / job.ticks());
            check(job.ticks() % 20 == 0, "Requires subsecond metering: " + job.path());
            for (int second=1; second<=job.ticks()/20; second++) {
                step(1, second==job.ticks()/20 ? 1 : 0, heat);
            }
        }

        private void step(int running, int done, int heat) {
            load.step(running, 0, done, 0, heat, false, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
            peakStress = Math.max(peakStress, load.stress());
            peakMiningDelay = Math.max(peakMiningDelay, load.extraDelay(IndustrialLoad.Mode.INDUSTRIAL));
            ticks += 20;
        }

        void idle(int delay) {
            check(delay % 20 == 0, "Fractional second");
            for (int i=0; i<delay; i+=20) step(0, 0, 0);
        }

        int recoverySeconds() {
            for (int seconds=0; seconds<=2400; seconds++) {
                if (load.canRetire(seconds)) return load.idle() ? seconds : -1;
                step(0, 0, 0);
            }
            // Site was suspended without reaching its idle threshold.
            return -1;
        }
    }

    private static final class Shipment {
        long stationEU, serviceEU, fuel, oxidizer, charge, elapsed;
        int trips, services, reserve, serviceFluid;
        void send(int grade, int count) {
            int travel = TransitPlan.duration("ceres", "earth", grade);
            int limit = Math.min(Rates.BATCH, Rates.SLOTS * 64);
            int[] debit = Rates.charge(travel);
            for (int sent=0; sent<count; sent+=limit) {
                int needed = TransitPlan.charge(grade, "ceres", "earth", elapsed + Rates.LOADING, true);
                if (reserve < needed) {
                    reserve += 1000;
                    services++;
                    serviceFluid += TransitPlan.fluid(grade);
                    serviceEU += (long)TransitPlan.power(grade) * TransitPlan.serviceTicks(grade);
                    elapsed += TransitPlan.serviceTicks(grade);
                    needed = TransitPlan.charge(grade, "ceres", "earth", elapsed + Rates.LOADING, true);
                }
                check(needed <= reserve, "Insufficient drive reserve");
                reserve -= needed;
                charge += needed;
                fuel += debit[0];
                oxidizer += debit[1];
                stationEU += debit[2];
                trips++;
                // Home at the receiver. Loading before positioning and again at the remote source.
                elapsed += 2L * (travel + Rates.LOADING);
            }
            check(1000L * services == charge + reserve, "Drive imbalance");
        }
    }

    private static final class Ledger {
        final Map<String,Long> stock = new TreeMap<>(), purchased = new TreeMap<>();
        void consume(PlanetProcess.Input input) {
            long got = Math.min(input.count(), stock.getOrDefault(input.name(), 0L));
            stock.merge(input.name(), -got, Long::sum);
            purchased.merge(input.name(), input.count()-got, Long::sum);
        }
        void produce(PlanetProcess.Input input) {
            if (input!=null) stock.merge(input.name(), (long)input.count(), Long::sum);
        }
        void run(Plant plant, PlanetProcess job) {
            job.inputs().forEach(this::consume);
            job.fluids().forEach(this::consume);
            produce(new PlanetProcess.Input(job.output(), job.amount()));
            produce(job.byproduct());
            produce(job.recoveredFluid());
            plant.run(job);
        }
        long remaining(String key) { return stock.getOrDefault(key,0L); }
        long fresh(String key) { return purchased.getOrDefault(key,0L); }
    }

    private static void compare(String route, int batches, int grade) {
        var plant = new Plant();
        var remote = new Plant();
        var shipment = new Shipment();
        var ledger = new Ledger();
        boolean imports = route.equals("remote");
        boolean recycle = route.equals("recycle");
        if (imports) {
            for (int i=0; i<batches; i++) ledger.run(remote, SEAL);
            shipment.send(grade, Math.toIntExact(ledger.remaining(SEAL.output())));
        }
        for (int i=0; i<batches; i++) {
            if (i==batches/2) plant.idle(BLACKOUT_TICKS);
            if (recycle) {
                for (int j=0; j<2; j++) {
                    ledger.run(plant, WASH);
                    ledger.run(plant, RECOVER);
                }
            } else if (!imports) ledger.run(plant, SEAL);
            ledger.run(plant, CELL);
        }
        long output = ledger.remaining(CELL.output());
        check(output == 4L*batches && ledger.remaining(SEAL.output())==0 && ledger.fresh(SEAL.output())==0,
                "Seal or product imbalance");
        check(ledger.remaining(WASH.byproduct().name())==0 && ledger.remaining("krypton")==0,
                "Unaccounted mesh or coolant");
        check(ledger.fresh("krypton")==batches*(recycle?2200L:2000L), "Krypton imbalance");
        check(ledger.remaining("coolant_pack")==batches*(recycle?8L:0L), "Pack imbalance");
        check(ledger.remaining(RECOVER.byproduct().name())==batches*(recycle?2L:0L), "Sample imbalance");
        long production = plant.eu + remote.eu;
        long expected = batches * (energy(CELL) + (recycle ? 2*(energy(WASH)+energy(RECOVER)) : energy(SEAL)));
        check(production==expected, "Production debit");
        long shipping = shipment.stationEU + shipment.serviceEU;
        long net = -production - shipping;
        long totalTicks = plant.ticks + remote.ticks + shipment.elapsed;
        int recovery = plant.recoverySeconds();
        int upstream = imports ? remote.recoverySeconds() : 0;
        check(recovery>0 && (!imports || upstream>0), "Recovery did not reach idle state");
        System.out.printf(Locale.ROOT,
                "%s,%d,%d,%d,%d,%d,%d,%.3f,%.3f,%.3f,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%d,%s,%d%n",
                route, output, production, shipment.stationEU, shipment.serviceEU, shipping, net,
                net/(double)output, shipping/(double)output, ledger.fresh("krypton")/(double)output,
                ledger.fresh("water"), ledger.remaining("coolant_pack"), ledger.remaining(RECOVER.byproduct().name()),
                shipment.trips, shipment.fuel, shipment.oxidizer, shipment.charge, shipment.services, shipment.reserve,
                totalTicks, BLACKOUT_TICKS, shipment.elapsed, plant.peakStress, plant.peakMiningDelay, recovery, upstream,
                shipment.services==0 ? "none" : grade==5 ? "helium" : "hydrogen", shipment.serviceFluid);
    }

    private static void verifyTemplates() {
        check(JOBS.size()==177 && PlanetProcess.all(true).size()==177, "Review template count");
        check(SEAL.output().equals(SurveySite.CERES.part(9)) && SEAL.amount()==2
                && RECOVER.output().equals(SEAL.output()) && RECOVER.amount()==1, "Seal chain changed");
        check(WASH.catalyst().equals(SurveySite.JUPITER.part(9)) && WASH.amount()==4
                && RECOVER.recoveredFluid().equals(new PlanetProcess.Input("krypton",900)), "Recovery changed");
        check(energy(WASH)==176947200L && energy(RECOVER)==235929600L && energy(CELL)==157286400L,
                "Review documented batch cost");
        check(TransitPlan.charge(0,"ceres","earth",0,true)==0 && TransitPlan.duration("ceres","earth",0)>0,
                "Conventional drive tariff changed");
    }

    // A separate, deliberately saturated site tests the idle cutoff. This is a
    // load-model input, independent of the number of simultaneous recipes a GT machine supports.
    private static void stress() {
        var load = new IndustrialLoad();
        load.recovery = 100;
        int parallel = 32;
        int heat = Rates.heat(491520L * parallel);
        for (int second=1; second<=600; second++) {
            load.step(parallel, 0, second%18==0 ? parallel : 0, 0, heat,
                    false, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
        }
        check(load.damage==100, "Saturation case no longer reaches maximum wear");
        int seconds=0;
        while (!load.canRetire(seconds) && seconds<=2400) {
            load.step(0, 0, 0, 0, 0, false, false, 0, -1, IndustrialLoad.Mode.INDUSTRIAL);
            seconds++;
        }
        check(load.idle() && seconds==1810, "Wear did not reach idle before retirement");
        System.out.printf(Locale.ROOT,"saturation,seconds=%d,damage=%.3f,stress=%d,idle=%s%n",
                seconds,load.damage,load.stress(),load.idle());
    }

    public static void main(String[] args) {
        verifyTemplates();
        if (args[0].equals("stress")) {
            stress();
            return;
        }
        int batches = Integer.parseInt(args[0]), grade = Integer.parseInt(args[1]);
        System.out.println("route,cells,production_eu,station_eu,drive_service_eu,freight_eu,net_eu,"
                +"net_eu_per_cell,freight_eu_per_cell,fresh_kr_mb_per_cell,water_mb,packs,samples,trips,"
                +"fuel_mb,oxidizer_mb,drive_debit,service_batches,drive_left,total_ticks,blackout_ticks,"
                +"freight_ticks,peak_stress,peak_mining_delay_ticks,recovery_s,remote_recovery_s,service_fluid,service_mb");
        for (var route : new String[]{"local","remote","recycle"}) compare(route, batches, grade);
    }
}
