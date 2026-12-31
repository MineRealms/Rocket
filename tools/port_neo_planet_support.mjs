import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, resolve } from 'node:path';

// Mechanical baseline for the platform ports; reviewed API fixes live in the Neo sources.
const root = resolve(import.meta.dirname, '..');
const names = ['ResidentBehavior', 'AlienTerritory', 'AlienSettlementLaw', 'AlienFarming', 'ResidentTactics'];
for (const name of names) {
    const relative = `src/main/java/cn/minerealms/ImmersiveAstra/civilization/${name}.java`;
    let source = readFileSync(resolve(root, 'forge', relative), 'utf8');
    for (const [from, to] of [
        ['import cn.minerealms.ImmersiveAstra.IA;', 'import cn.minerealms.ImmersiveAstra.Astra;'],
        ['IA.MODID', 'Astra.MOD_ID'],
        ['net.minecraftforge.fml.common.Mod', 'net.neoforged.fml.common.EventBusSubscriber'],
        ['@Mod.EventBusSubscriber', '@EventBusSubscriber'],
        ['net.minecraftforge.eventbus.api.', 'net.neoforged.bus.api.'],
        ['net.minecraftforge.event.ForgeEventFactory', 'net.neoforged.neoforge.event.EventHooks'],
        ['ForgeEventFactory.getMobGriefingEvent', 'EventHooks.canEntityGrief'],
        ['net.minecraftforge.event.', 'net.neoforged.neoforge.event.'],
        ['net.minecraftforge.fml.', 'net.neoforged.fml.'],
        ['import net.minecraftforge.registries.ForgeRegistries;', 'import net.minecraft.core.registries.BuiltInRegistries;'],
        ['ForgeRegistries.ENTITY_TYPES', 'BuiltInRegistries.ENTITY_TYPE'],
        ['ForgeRegistries.ITEMS', 'BuiltInRegistries.ITEM'],
        ['ForgeRegistries.BLOCKS', 'BuiltInRegistries.BLOCK'],
        ['net.neoforged.neoforge.event.entity.living.LivingEvent', 'net.neoforged.neoforge.event.tick.EntityTickEvent'],
        ['LivingEvent.LivingTickEvent', 'EntityTickEvent.Post'],
        ['LivingDamageEvent event', 'LivingDamageEvent.Post event'],
        ['event.getAmount()', 'event.getNewDamage()'],
        ['RandomizableContainerBlockEntity', 'RandomizableContainerBlockEntity'],
        ['supplies.fromTag(mob.getPersistentData().getList(SUPPLIES, Tag.TAG_COMPOUND))', 'supplies.fromTag(mob.getPersistentData().getList(SUPPLIES, Tag.TAG_COMPOUND), mob.registryAccess())'],
        ['supplies.createTag()', 'supplies.createTag(mob.registryAccess())'],
        ['public CompoundTag save(CompoundTag data)', 'public CompoundTag save(CompoundTag data, net.minecraft.core.HolderLookup.Provider provider)'],
        ['public CompoundTag save(CompoundTag root)', 'public CompoundTag save(CompoundTag root, net.minecraft.core.HolderLookup.Provider provider)'],
    ]) source = source.replaceAll(from, to);
    source = source.replaceAll(/!([A-Za-z_]\w*)\.hasTag\(\)/g, '$1.getComponentsPatch().isEmpty()');
    source = source.replaceAll(/([A-Za-z_]\w*)\.hasTag\(\)/g, '!$1.getComponentsPatch().isEmpty()');
    const target = resolve(root, 'neoforge', relative);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(target, source);
    console.log(`Ported baseline ${name}`);
}
