package cn.minerealms.astracivilization.bandfolk;

import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Checkpoint140Tests {
    @GameTest(template="hand_meadow",batch="checkpoint140")
    public static void manualSaveCannotBeOvertaken(GameTestHelper t) {
        try { exercise(t); }
        catch (IOException io) { throw new AssertionError(io); }
    }
    private static void exercise(GameTestHelper t) throws IOException {
        var dir=Files.createTempDirectory("bandfolk-checkpoint-");
        var target=dir.resolve("test.dat").toFile();
        var live=new CompoundTag();
        var data=new SavedData() {
            @Override public CompoundTag save(CompoundTag ignored, net.minecraft.core.HolderLookup.Provider provider) {return live.copy();}
        };
        try {
            CheckpointFiles.collect(true);
            CheckpointFiles.begin();
            live.putInt("Count",1);
            data.setDirty();
            data.save(target,t.getLevel().registryAccess());
            t.assertTrue(CheckpointFiles.submitted()==1 && !data.isDirty(),"No asynchronous snapshot");
            // Re-dirtying the same file must not force disk I/O on the tick thread.
            live.putInt("Count",9);
            data.setDirty();
            data.save(target.toPath().toFile(),t.getLevel().registryAccess());
            t.assertTrue(CheckpointFiles.submitted()==2 && !target.exists(),
                    "Periodic staging blocked on a previous snapshot");
            live.putInt("Count",2);
            CheckpointFiles.end();
            data.setDirty();
            CheckpointFiles.collect(true);
            t.assertTrue(data.isDirty() && NbtIo.readCompressed(target.toPath(), net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data").getInt("Count")==9,
                    "Writer followed live storage or cleared a later edit");
            CheckpointFiles.begin();
            data.save(target,t.getLevel().registryAccess());
            CheckpointFiles.end();
            live.putInt("Count",3);
            data.setDirty();
            data.save(target,t.getLevel().registryAccess());
            CheckpointFiles.collect(true);
            net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete();
            var saved=NbtIo.readCompressed(target.toPath(), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            t.assertTrue(saved.contains("DataVersion") && !data.isDirty() &&
                    saved.getCompound("data").getInt("Count")==3,"Manual flush lost newest value");
        } finally {
            CheckpointFiles.collect(true);
            Files.deleteIfExists(target.toPath());
            Files.deleteIfExists(dir);
        }
        t.succeed();
    }
}
