package cn.minerealms.ImmersiveAstra.bandfolk;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid="bandfolk", bus=Mod.EventBusSubscriber.Bus.MOD)
public record HandSpawns() implements BiomeModifier {
    private static final net.minecraft.tags.TagKey<Biome> BIOMES=net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BIOME,ResourceLocation.fromNamespaceAndPath("bandfolk","has_hands"));
    private static final Codec<HandSpawns> CODEC=Codec.unit(new HandSpawns());
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS,ResourceLocation.fromNamespaceAndPath("bandfolk","hands"),()->CODEC);
    }
    @Override public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        int weight=BandConfig.get().spawnWeight;
        if(phase==Phase.ADD && weight>0 && biome.is(BIOMES))
            builder.getMobSpawnSettings().addSpawn(MobCategory.CREATURE,new MobSpawnSettings.SpawnerData(Bandfolk.HAND.get(),weight,1,2));
    }
    @Override public Codec<? extends BiomeModifier> codec(){return CODEC;}
}
