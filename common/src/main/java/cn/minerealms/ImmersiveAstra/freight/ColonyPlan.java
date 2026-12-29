package cn.minerealms.ImmersiveAstra.freight;

import java.util.*;

/** Pure progression rules. The freight book owns all mutations, including physical stock. */
final class ColonyPlan {
    record Need(String item, int count) {}
    enum Phase {
        EXCHANGE(need("geo_mars_09",4), need("geo_venus_09",2), need("geo_mercury_09",2)),
        CRYOGENICS(need("geo_ceres_09",4), need("geo_ganymede_09",2), need("geo_jupiter_orbit_10",1)),
        HABITAT(need("geo_saturn_rings_09",2), need("geo_enceladus_09",2),
                need("geo_proxima_centauri_b_09",2), need("geo_barnarda_c_09",1)),
        RESILIENCE(need("dust_filter",4), need("coolant_pack",2), need("maintenance_kit",2)),
        AUTONOMOUS(),
        EXPEDITION(need("heavy_elevator_rail_laminate",2), need("pressure_laminate",8),
                need("cryogenic_manifold",2), need("environmental_service",1), need("s0_station_kit",1)),
        COMMISSION(), SETTLED();
        final List<Need> needs;
        Phase(Need... needs) {this.needs=List.of(needs);}
        private static Need need(String id,int count) {return new Need("immersiveastra:"+id,count);}
    }
    static final long REQUIRED_EU = 524288L * 1200;
    final UUID home;
    UUID secondary;
    String secondBody="", destination="";
    Phase phase=Phase.EXCHANGE;
    final Map<String,Integer> paid=new HashMap<>();
    long eu;
    int production;
    boolean trial;
    ColonyPlan(UUID home) {this.home=Objects.requireNonNull(home);}

    int crew() {
        return switch(phase) {
            case EXCHANGE -> 0;
            case CRYOGENICS -> 2;
            case HABITAT -> 4;
            case RESILIENCE -> 6;
            case AUTONOMOUS, EXPEDITION, COMMISSION -> 8;
            case SETTLED -> 12;
        };
    }

    int due(String item) {
        for(var n: phase.needs)
            if(n.item.equals(item))return Math.max(0,n.count-paid.getOrDefault(item,0));
        return 0;
    }
    boolean select(UUID station,String body) {
        if(phase!=Phase.AUTONOMOUS || station==null || home.equals(station)
                || body.isBlank() || earth(body))return false;
        secondary=station;
        secondBody=body;
        phase=Phase.EXPEDITION;
        production=0;
        trial=false;
        return true;
    }
    boolean canRelocate(UUID station, String body) {
        return secondary != null && station != null && !station.equals(home) && !station.equals(secondary)
                && !secondBody.isBlank() && !earth(secondBody) && secondBody.equals(body)
                && (phase == Phase.EXPEDITION || phase == Phase.COMMISSION || phase == Phase.SETTLED);
    }

    static boolean earth(String id) {return id.equals("earth") || id.endsWith(":earth") || id.endsWith(":overworld");}

    // A late Earth supply resets the local manufacturing proof. Already bought structures remain.
    boolean importFromEarth(UUID to,String from) {
        if(phase!=Phase.EXPEDITION || !secondary.equals(to) || !earth(from) || production==0)return false;
        production=0;
        return true;
    }
    boolean made(UUID station,String path) {
        boolean drill=phase==Phase.RESILIENCE && home.equals(station) && trial;
        if(!drill && (phase!=Phase.EXPEDITION || !secondary.equals(station)))return false;
        int before=production;
        if(drill) {
            production |= switch (path) {
                case "centrifuge/planetary/saturn_rings/ice_wash" -> 1;
                case "centrifuge/planetary/enceladus/coolant_recovery" -> 2;
                case "assembly_line/planetary/uv/krypton_cell" -> 4;
                default -> 0;
            };
        } else {
            production |= switch (path) {
                case "forming_press/industry/ev/pressure_laminate",
                        "forming_press/industry/ev/pressure_laminate_dural" -> 1;
                case "assembly_line/industry/luv/cryogenic_manifold",
                        "assembly_line/planetary/luv/heat_exchanger" -> 2;
                case "assembly_line/heavy_elevator/rail_laminate" -> 4;
                default -> 0;
            };
        }
        if(before==production)return false;
        advance();
        return true;
    }
    boolean generate(UUID station,long delivered) {
        if(phase!=Phase.RESILIENCE || !home.equals(station) || !trial || delivered<=0 || eu>=REQUIRED_EU)return false;
        eu+=Math.min(delivered,REQUIRED_EU-eu);
        advance();
        return true;
    }
    boolean accepts(UUID sourceStation,String from,UUID targetStation,String to) {
        if(from.equals(to) || from.isBlank() || to.isBlank())return false;
        if(phase==Phase.EXPEDITION)
            return production==7 && secondary.equals(sourceStation) && secondBody.equals(from)
                    && !earth(to) && targetStation==null && (destination.isEmpty() || destination.equals(to));
        return home.equals(targetStation) && !phase.needs.isEmpty() && (phase!=Phase.RESILIENCE || trial);
    }
    void record(String item,int count,String body) {
        if(count<=0 || count>due(item))throw new IllegalArgumentException("Invalid colony delivery");
        if(phase==Phase.EXPEDITION)destination=body;
        paid.merge(item,count,Integer::sum);
        advance();
    }
    private void advance() {
        if(phase.needs.isEmpty() || phase.needs.stream().anyMatch(n->due(n.item)>0))return;
        if(phase==Phase.RESILIENCE && (!trial || production!=7 || eu<REQUIRED_EU))return;
        paid.clear();
        phase=Phase.values()[phase.ordinal()+1];
        production=0;
        trial=false;
    }
}
