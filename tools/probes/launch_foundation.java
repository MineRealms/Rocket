net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
if (s == null || !System.getProperty("user.dir").replace('\\', '/').endsWith("/.local-cache/gcyr-client"))
    throw new IllegalStateException("Use the isolated GCYR validation client");
String action = args.length == 0 ? "status" : String.valueOf(args[0]);
java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
Runnable task = () -> {
    try {
        net.minecraft.server.level.ServerLevel level = s.overworld();
        net.minecraft.core.BlockPos anchor = new net.minecraft.core.BlockPos(31, 206, 0);
        net.minecraft.core.BlockPos broken = new net.minecraft.core.BlockPos(0, 207, 0);
        net.minecraft.core.BlockPos input = new net.minecraft.core.BlockPos(25, 206, 0);
        net.minecraft.server.level.ServerPlayer player = s.getPlayerList().getPlayers().get(0);
        if (action.equals("prepare")) {
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.teleportTo(level, 100, 245, -65, 36, 18);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            level.setDayTime(6000);
            System.setProperty("immersiveastra.test.foundation", "prepared");
            answer.complete("prepared"); return;
        }
        if (!"prepared".equals(System.getProperty("immersiveastra.test.foundation")))
            throw new IllegalStateException("Prepare the isolated test site first");
        var machine = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, anchor);
        if (action.equals("build")) {
            if (machine != null) throw new IllegalStateException("Test controller already exists");
            for (int cx = 0; cx < 4; cx++) for (int cz = 0; cz < 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) {
                    answer.complete("chunks pending"); return;
                }
            for (var cell : cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells()) {
                var pos = new net.minecraft.core.BlockPos(cell.x(), 200 + cell.y(), cell.z());
                if (!level.m_46859_(pos)) throw new IllegalStateException("Occupied test cell: " + pos);
            }
            for (var cell : cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells()) {
                if (cell.symbol() == 'S') continue;
                net.minecraft.world.level.block.Block block;
                switch (cell.symbol()) {
                    case 'E': block = com.gregtechceu.gtceu.common.data.GTMachines.ENERGY_INPUT_HATCH[4].getBlock(); break;
                    case 'I': block = com.gregtechceu.gtceu.common.data.GTMachines.ITEM_IMPORT_BUS[4].getBlock(); break;
                    case 'F': block = com.gregtechceu.gtceu.common.data.GTMachines.FLUID_IMPORT_HATCH[4].getBlock(); break;
                    case 'O': block = com.gregtechceu.gtceu.common.data.GTMachines.ITEM_EXPORT_BUS[4].getBlock(); break;
                    case 'D': block = com.gregtechceu.gtceu.common.data.GTMachines.FLUID_EXPORT_HATCH[4].getBlock(); break;
                    default: block = com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get();
                }
                level.setBlockAndUpdate(new net.minecraft.core.BlockPos(cell.x(), 200 + cell.y(), cell.z()),
                        block.m_49966_());
            }
            level.setBlockAndUpdate(anchor,
                    cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexRegistration.LAUNCH_COMPLEX.getBlock().m_49966_());
            machine = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, anchor);
            machine.setFrontFacing(net.minecraft.core.Direction.NORTH);
            for (var cell : cn.minerealms.ImmersiveAstra.launch.FoundationLayout.requiredCells()) if (cell.port()) {
                var port = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,
                        new net.minecraft.core.BlockPos(cell.x(), 200 + cell.y(), cell.z()));
                port.setFrontFacing(net.minecraft.core.Direction.NORTH);
            }
        }
        if (!(machine instanceof cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine))
            throw new IllegalStateException("Launch controller missing");
        var controller = (cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine) machine;
        if (action.equals("view-ports")) {
            player.teleportTo(level, 31.5, 205, -3, 0, 2);
        } else if (action.equals("seed-cargo")) {
            if (!controller.foundationReady()) throw new IllegalStateException("Structure not formed");
            var bus = (com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)
                    com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, input);
            net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                    new net.minecraft.resources.ResourceLocation("minecraft", "diamond"));
            var remainder = bus.getInventory().insertItem(0, new net.minecraft.world.item.ItemStack(item, 7), false);
            if (!remainder.m_41619_()) throw new IllegalStateException("Test cargo was rejected");
        } else if (action.equals("break")) {
            if (!controller.foundationReady()) throw new IllegalStateException("Structure not formed before removal");
            long revision = controller.structureRevision();
            level.removeBlock(broken, false);
            if (controller.foundationReady() || controller.structureRevision() == revision)
                throw new IllegalStateException("Required block removal did not invalidate immediately");
        } else if (action.equals("restore")) {
            level.setBlockAndUpdate(broken, com.gregtechceu.gtceu.common.data.GTBlocks.CASING_STEEL_SOLID.get().m_49966_());
        }
        var handler = ((com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine)
                com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level, input)).getInventory();
        com.google.gson.JsonObject result = new com.google.gson.JsonObject();
        result.addProperty("formed", controller.isFormed());
        result.addProperty("ready", controller.foundationReady());
        result.addProperty("revision", controller.structureRevision());
        result.addProperty("ports", controller.getParts().size());
        result.addProperty("cargo", handler.getStackInSlot(0).m_41613_());
        result.addProperty("error", String.valueOf(controller.getMultiblockState().error));
        result.addProperty("layoutMatches", controller.worldPosition(
                new cn.minerealms.ImmersiveAstra.launch.FoundationLayout.Cell(25, 6, 0, 'I')).equals(input));
        answer.complete(result.toString());
    } catch (Throwable error) { answer.completeExceptionally(error); }
};
if (s.isSameThread()) task.run(); else s.execute(task);
return answer.get(45, java.util.concurrent.TimeUnit.SECONDS);
