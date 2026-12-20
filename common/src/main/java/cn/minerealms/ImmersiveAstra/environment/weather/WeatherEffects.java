package cn.minerealms.ImmersiveAstra.environment.weather;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.Vector3f;

/** Uses the normal depth-tested particle pipeline. No framebuffer, shaderpack or global fog overrides. */
final class WeatherEffects {
    private WeatherEffects() {}

    static BlockPos vent(ServerLevel level, BlockPos pos, SpaceWeather event) {
        if (event == SpaceWeather.SULFUR) {
            // Underground Venus exhausts are block entities. Look only in loaded chunks.
            for (int cx = (pos.getX()-5)>>4; cx <= (pos.getX()+5)>>4; cx++)
                for (int cz = (pos.getZ()-5)>>4; cz <= (pos.getZ()+5)>>4; cz++) {
                    var chunk = level.getChunkSource().getChunkNow(cx,cz);
                    if (chunk == null) continue;
                    for (var at : chunk.getBlockEntitiesPos()) {
                        if (!at.closerThan(pos,6)) continue;
                        var id = BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at).getBlock());
                        if (id.getPath().equals("venus_thermal_vent") && id.getNamespace().equals("immersiveastra")) return at;
                    }
                }
            return null;
        }
        String expected = switch (event) {
            case METHANE -> "methane_geyser";
            case PLUME -> "ice_geyser";
            case VAPOUR -> "brine_fumarole";
            case ASH -> "sulfur_fumarole";
            default -> null;
        };
        if (expected == null) return null;
        var cursor = new BlockPos.MutableBlockPos();
        BlockPos nearest = null;
        double best = 37;
        // At most 113 heightmap reads per active second, with no vertical scan.
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            if (x*x+z*z >= best) continue;
            cursor.set(pos.getX()+x, pos.getY(), pos.getZ()+z);
            if (!level.hasChunkAt(cursor)) continue;
            cursor.setY(level.getHeight(Heightmap.Types.WORLD_SURFACE,cursor.getX(),cursor.getZ())-1);
            double distance = cursor.distSqr(pos);
            if (distance < best && level.getBlockState(cursor).getBlock() instanceof WeatherGeology.Vent vent
                    && BuiltInRegistries.BLOCK.getKey(vent).getPath().equals(expected)) {
                nearest = cursor.immutable();
                best = distance;
            }
        }
        return nearest;
    }

    static void render(ServerPlayer p, SpaceWeather event, int strength, BlockPos source) {
        var level = p.serverLevel();
        double x = p.getX(), y = p.getY(), z = p.getZ();
        int rgb = event.color;
        var color = new DustParticleOptions(new Vector3f((rgb>>16)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f),1.25f);
        if (event == SpaceWeather.GEOMAGNETIC || event == SpaceWeather.AURORA) {
            if (event == SpaceWeather.GEOMAGNETIC && level.isDay()) return;
            double t = level.getGameTime()*.014;
            for (int k = -2; k <= 2; k++)
                spawn(p,color,x+k*3,y+12+2*Math.sin(t+k),z+10+Math.cos(t+k)*2,8,1.5,1.3,.35,.01);
            return;
        }
        if (source != null) {
            // A narrow column blooms into a broad fan above the vent. A capped vent never draws.
            double h = 1.5 + strength * 1.7;
            for (int i=0;i<3;i++) {
                double width = .12+i*.26;
                spawn(p,color,source.getX()+.5,source.getY()+1.15+i*h*.42,source.getZ()+.5,
                        8+strength*3,width,.38+i*.2,width,.03);
            }
            spawn(p,event == SpaceWeather.ASH ? ParticleTypes.LAVA : ParticleTypes.CLOUD,
                    source.getX()+.5,source.getY()+1.2,source.getZ()+.5,6,.18,.16,.18,.08);
        }
        ParticleOptions accent = switch (event) {
            case FLARE, SOLAR_WIND, RADIATION -> ParticleTypes.ELECTRIC_SPARK;
            case METHANE -> ParticleTypes.FALLING_WATER;
            case SHARDS, QUAKE, PLUME, FROST -> ParticleTypes.SNOWFLAKE;
            case ASH, SULFUR -> ParticleTypes.ASH;
            case TIDE -> ParticleTypes.SQUID_INK;
            default -> color;
        };
        double height = switch (event) {
            case DUST, QUAKE, TIDE -> .3;
            case SHARDS, METHANE, ASH -> 4;
            default -> 1.7;
        };
        spawn(p,accent,x,y+height,z,6*strength,3,.6,3,.06);
        if (accent != color) spawn(p,color,x,y+1,z,4*strength,3,1,3,.02);
    }

    private static void spawn(ServerPlayer player, ParticleOptions type, double x, double y, double z, int count,
                              double dx, double dy, double dz, double speed) {
        player.serverLevel().sendParticles(player,type,false,x,y,z,count,dx,dy,dz,speed);
    }
}
