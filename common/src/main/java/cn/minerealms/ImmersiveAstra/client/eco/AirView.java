package cn.minerealms.ImmersiveAstra.client.eco;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3f;

/** Only blend the non-shader planet fog pass. Never override fluid or flight transitions. */
public final class AirView {
    private static String world="";
    private static long updated;
    private static float haze,air,targetHaze,targetAir;
    public static void sync(CompoundTag tag) {
        var next=tag.getString("world");
        long now=System.nanoTime();
        if(!world.equals(next) || now-updated>8_000_000_000L) {
            haze=air=targetAir=targetHaze=0;
            world=next;
        }
        interpolate(now);
        updated=now;
        targetHaze=tag.getInt("haze")*.0027f;
        targetAir=tag.getInt("baseline")*.005f;
    }
    private static void interpolate(long now) {
        float t=Math.min(1f,(now-updated)/1_000_000_000f);
        air+=(targetAir-air)*t;
        haze+=(targetHaze-haze)*t;
    }
    public static void tint(ClientLevel level,Vector3f fog) {
        long now=System.nanoTime();
        if(now-updated>8_000_000_000L || !world.equals(level.dimension().location().toString()))return;
        float t=Math.min(1f,(now-updated)/1_000_000_000f);
        float oxygen=air+(targetAir-air)*t, dust=haze+(targetHaze-haze)*t;
        float v=Math.max(fog.x,Math.max(fog.y,fog.z));
        fog.x+=(.59f*v-fog.x)*oxygen;
        fog.y+=(.81f*v-fog.y)*oxygen;
        fog.z+=(v-fog.z)*oxygen;
        fog.x+=(v-fog.x)*dust;
        fog.y+=(.70f*v-fog.y)*dust;
        fog.z+=(.41f*v-fog.z)*dust;
    }
    private AirView(){}
}
