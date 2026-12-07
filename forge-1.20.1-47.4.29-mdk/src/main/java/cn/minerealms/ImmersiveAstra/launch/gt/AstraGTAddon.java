package cn.minerealms.ImmersiveAstra.launch.gt;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;

@GTAddon
public final class AstraGTAddon implements IGTAddon {
    @Override public GTRegistrate getRegistrate() { return LaunchComplexRegistration.REGISTRATE; }
    @Override public void initializeAddon() {}
    @Override public String addonModId() { return ExampleMod.MODID; }
}
