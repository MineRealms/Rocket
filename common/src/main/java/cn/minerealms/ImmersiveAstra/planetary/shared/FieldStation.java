package cn.minerealms.ImmersiveAstra.planetary.shared;

import cn.minerealms.ImmersiveAstra.planetary.PlanetContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Manual sample recovery is server-authoritative. No polling, inventory blocks or chunk tickets. */
public final class FieldStation {
    private FieldStation() {}

    public static boolean use(ServerPlayer p, BlockPos hit, InteractionHand hand) {
        if (hand!=InteractionHand.MAIN_HAND || p.isSpectator() || p.isShiftKeyDown()) return false;
        var level=p.serverLevel();
        if (!level.hasChunkAt(hit) || !hit.closerToCenterThan(p.position(),8)) return false;
        var key=BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit).getBlock());
        if (!"immersiveastra".equals(key.getNamespace())) return false;
        var site=SurveySite.station(key.getPath()).orElse(null);
        if (site==null) return false;
        var held=p.getMainHandItem();
        boolean first=key.getPath().endsWith("_05");
        int other=first?6:5;
        var kit=PlanetContent.item(site.part(7));
        if (!held.isEmpty() && !held.is(kit)) return false;
        if (!site.dimension.equals(level.dimension().location().toString())) {
            return tell(p,"location",Component.translatable("ia.geo.site."+site.id));
        }
        BlockPos paired=null;
        for (var d:Direction.Plane.HORIZONTAL) {
            var at=hit.relative(d);
            if (level.hasChunkAt(at) && level.getBlockState(at).is(PlanetContent.block(site.part(other)))) {
                paired=at;
                break;
            }
        }
        if (paired==null) return tell(p,"pair",PlanetContent.block(site.part(other)).getName());
        var a=first?hit:paired;
        var b=first?paired:hit;
        if (!level.getBlockState(a.below()).is(PlanetContent.block(site.part(3)))
                || !level.getBlockState(b.below()).is(PlanetContent.block(site.part(4))))
            return tell(p,"base",PlanetContent.block(site.part(5)).getName(),PlanetContent.block(site.part(3)).getName(),
                    PlanetContent.block(site.part(6)).getName(),PlanetContent.block(site.part(4)).getName());
        var core=PlanetContent.item(site.part(2));
        boolean bonus=site.favorable(a.getY(),level.canSeeSky(a.above()),level.getMaxLocalRawBrightness(a.above()),
                level.getDayTime(),Math.max(Math.abs(a.getX()),Math.abs(a.getZ())));
        int weather = cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather.sampling(level,a);
        if (weather != 0) bonus = weather > 0;
        var sample=PlanetContent.item(site.part(8));
        if (held.isEmpty()) return tell(p,"hint",kit.getDescription(),core.getDescription(),sample.getDescription(),
                bonus?2:1,Component.translatable(weather == 0 ? "ia.geo.bonus."+site.id
                        : weather > 0 ? "ia.weather.rich" : "ia.weather.disturbed"));
        if (!p.mayBuild() || !level.mayInteract(p,a) || !level.mayInteract(p,b)) return true;
        if (p.getCooldowns().isOnCooldown(kit)) return true;
        var feed=p.getInventory().items.stream().filter(stack -> stack.is(core) && !stack.isEmpty()).findFirst().orElse(null);
        if (!p.isCreative() && feed==null) return tell(p,"core",core.getDescription());
        if (!p.isCreative()) {
            feed.shrink(1);
            held.shrink(1);
        }
        p.getInventory().placeItemBackInInventory(new ItemStack(sample,bonus?2:1));
        p.getInventory().setChanged();
        p.getCooldowns().addCooldown(kit,20);
        level.playSound(null,a,net.minecraft.sounds.SoundEvents.COPPER_HIT,net.minecraft.sounds.SoundSource.BLOCKS,0.7f,bonus?1.4f:0.9f);
        return tell(p,"collected",sample.getDescription(),bonus?2:1);
    }

    private static boolean tell(ServerPlayer p,String key,Object... args) {
        p.displayClientMessage(Component.translatable("ia.geo."+key,args),true);
        return true;
    }
}
