package cn.minerealms.ImmersiveAstra.planetary.shared;

import java.util.*;
import static cn.minerealms.ImmersiveAstra.planetary.shared.SurveySite.*;

/** Check the base path without GTCA, GTNN or Pollution. Only world drops seed the new materials. */
public final class PlanetIndustryAssertions {
    private static final List<PlanetProcess> JOBS = PlanetProcess.all(true);

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static boolean available(Set<String> stock, String name) {
        if (name.equals("@gtca_plate") || name.matches("(gtca|gtnn|pollution):.*")) return false;
        return !name.startsWith("geo_") || stock.contains(name);
    }

    private static Set<String> reachable(int tier, boolean field) {
        var stock = new HashSet<String>();
        for (var site : values()) {
            if (site.tier <= tier && site.sourceRocks.isEmpty() && site != BELT) stock.add(site.part(1));
        }
        int before;
        do {
            before = stock.size();
            for (var job : JOBS) {
                if (job.tier() > tier && !job.path().startsWith("uv/krypton_")) continue;
                if (!available(stock, job.research()) || !available(stock, job.catalyst())) continue;
                if (job.inputs().stream().anyMatch(i -> !available(stock,i.name()))) continue;
                if (job.fluids().stream().anyMatch(i -> !available(stock,i.name()))) continue;
                stock.add(job.output());
            }
            if (field) for (var site : values()) {
                if (site.tier > tier) continue;
                boolean ready = true;
                for (int part=2; part<=7; part++) ready &= stock.contains(site.part(part));
                if (ready) stock.add(site.part(8));
            }
        } while (stock.size() > before);
        return stock;
    }

    public static void main(String[] args) {
        var paths = new HashSet<String>();
        for (var job : JOBS) {
            check(paths.add(job.path()), "Duplicate " + job.path());
            check(job.ticks()>0 && job.amount()>0 && job.tier()>=4 && job.tier()<=8, job.path());
            check((job.machine()==PlanetProcess.Machine.LINE)==!job.research().isEmpty(), "Research " + job.path());
        }
        var alternate = PlanetProcess.all(false);
        check(alternate.size()==JOBS.size(), "Missing alternate carrier path");
        check(alternate.stream().noneMatch(j -> j.toString().contains("living_magic_biofilm")), "Missing item referenced");
        check(alternate.stream().anyMatch(j -> j.output().equals("pollution:primitive_meat")
                && j.inputs().contains(new PlanetProcess.Input("pollution:sterile_slate_blank",1))),"Carrier return");
        var factoryOnly = reachable(8,false);
        for (var site : values()) {
            var stock = reachable(site.tier,true);
            for (int part=1; part<=10; part++) check(stock.contains(site.part(part)), "Unreachable " + site.part(part));
            check(!factoryOnly.contains(site.part(8)), "Skipped first visit " + site);
            check(station(site.part(5)).orElseThrow()==site && station(site.part(6)).orElseThrow()==site, site.id);
            check(station(site.part(4)).isEmpty(),site.id);
            var batch=JOBS.stream().filter(j -> j.path().equals(site.id+"/repeat_sample")).findFirst().orElseThrow();
            check(batch.catalyst().equals(site.part(10)) && batch.output().equals(site.part(8)),batch.path());
        }
        check(reachable(7,true).containsAll(List.of("krypton_drive","krypton_cell")), "UV travel depends on UV destination");
        check(!reachable(6,true).contains("krypton_drive"), "Skipped ZPM");
        check(!BELT.favorable(0,false,0,0,127) && BELT.favorable(0,false,0,0,128),"Range");
        check(!PLUTO.favorable(80,true,0,23000,0) && PLUTO.favorable(80,true,0,13000,0),"Night");
        check(!BARNARD.favorable(60,false,0,0,0) && BARNARD.favorable(59,false,0,0,0),"Depth");
        System.out.println("Checked " + paths.size() + " processes across " + values().length + " sites");
    }
}
