package cn.minerealms.ImmersiveAstra.freight;

import java.util.UUID;

/** Pure route-plan regression; no world or client is needed. */
public final class InterplanetaryFreightAssertions {
    public static void main(String[] args) {
        var earth = new InterplanetaryFreight.Endpoint("immersiveastra:earth", UUID.randomUUID());
        var moon = new InterplanetaryFreight.Endpoint("immersiveastra:moon", null);
        var mars = new InterplanetaryFreight.Endpoint("immersiveastra:mars", null);
        check(InterplanetaryFreight.homeBodyMatches("earth", earth, moon), "earth home accepts orbital to surface");
        check(InterplanetaryFreight.homeBodyMatches("immersiveastra:moon", earth, moon), "namespaced moon home accepts surface endpoint");
        check(!InterplanetaryFreight.homeBodyMatches("mars", earth, moon), "unrelated home body rejected");
        check(InterplanetaryFreight.homeBodyMatches("earth", earth, earth), "home body matching is independent of route selection");

        var plan = new InterplanetaryFreight.RoutePlan(UUID.randomUUID(), earth.station(), earth, mars);
        var restored = InterplanetaryFreight.RoutePlan.read(plan.save());
        check(restored != null && restored.equals(plan), "route plan survives NBT round trip");
        var surfacePlan = new InterplanetaryFreight.RoutePlan(UUID.randomUUID(), UUID.randomUUID(), moon, mars);
        check(surfacePlan.startsAtHome("moon"), "surface source on the freighter home body loads on the first leg");
        check(!surfacePlan.startsAtHome("earth"), "surface source on another body requires remote loading");
        var surface = new InterplanetaryFreight.Endpoint("immersiveastra:moon", null);
        var tag = surface.save();
        check(!tag.hasUUID("Station") && InterplanetaryFreight.Endpoint.read(tag).equals(surface),
                "surface endpoint keeps a null station without inventing an anchor");
        System.out.println("Interplanetary freight assertions passed");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
