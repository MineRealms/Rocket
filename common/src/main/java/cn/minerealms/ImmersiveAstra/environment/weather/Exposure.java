package cn.minerealms.ImmersiveAstra.environment.weather;

/** Local observation at the player's feet. No references to worlds or players escape the sample. */
record Exposure(int x, int y, int z, int second, int duration, int phase, int depth,
                String biome, boolean wet, boolean sky, boolean nearVent) {}
