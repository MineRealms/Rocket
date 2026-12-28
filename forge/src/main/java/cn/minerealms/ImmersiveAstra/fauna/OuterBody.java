package cn.minerealms.ImmersiveAstra.fauna;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

abstract class OuterBody extends PathfinderMob {
    OuterBody(EntityType<? extends PathfinderMob> type, Level level) { super(type, level); }
    @Override public boolean canBreatheUnderwater() { return true; }
}
