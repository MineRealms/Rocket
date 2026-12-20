package cn.minerealms.ImmersiveAstra.rocket;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

public final class S50SupplyAssertions {
    private S50SupplyAssertions() {}

    public static void verify() {
        var station = UUID.randomUUID();
        var owner = UUID.randomUUID();
        var other = UUID.randomUUID();
        var vehicle = UUID.randomUUID();
        var cargo = new ListTag();
        var namedStack = new CompoundTag();
        namedStack.putString("id", "minecraft:book");
        var metadata = new CompoundTag();
        metadata.putString("name", "Signed S-50 cargo");
        namedStack.put("metadata", metadata);
        cargo.add(namedStack);
        var ledger = new S50SupplyReceipts();
        if (!ledger.receive(vehicle, station, owner, cargo) || ledger.signed(vehicle, other)
                || ledger.receive(vehicle, other, owner, cargo))
            throw new AssertionError("S-50 cargo ownership or station binding");
        cargo.clear();
        var reloaded = new S50SupplyReceipts();
        reloaded.load(ledger.save(new CompoundTag()));
        var parcel = reloaded.next(station);
        if (!reloaded.signed(vehicle, owner) || parcel == null || !parcel.stacks().getCompound(0).equals(namedStack))
            throw new AssertionError("S-50 receipt and exact cargo were not restored");
        var held = reloaded.reserve(parcel, owner, true, new ListTag());
        var afterIntent = reloadFromDisk(reloaded);
        var holdAfterRestart = afterIntent.pending(owner);
        if (afterIntent.next(station) != null || holdAfterRestart == null || !held.token().equals(holdAfterRestart.token())
                || afterIntent.pending(other) != null || !holdAfterRestart.hadSave())
            throw new AssertionError("An unresolved player claim lost its owner or made the station parcel available again");

        var interrupted = afterIntent.copy();
        interrupted.resolve(holdAfterRestart, false);
        if (reloadFromDisk(interrupted).next(station) == null)
            throw new AssertionError("A claim interrupted before saving the player did not return to station custody");

        // A restart with the token in the player's saved inventory finalizes the claim without another payout.
        afterIntent.resolve(holdAfterRestart, true);
        reloaded = reloadFromDisk(afterIntent);
        if (reloaded.next(station) != null || reloaded.pending(owner) != null || !reloaded.signed(vehicle, owner))
            throw new AssertionError("A claim committed to player data was payable again after restart");
        var retryCargo = new ListTag();
        retryCargo.add(namedStack);
        if (!reloaded.receive(vehicle, station, owner, retryCargo) || reloaded.next(station) != null)
            throw new AssertionError("A previously collected S-50 shipment was delivered again");
        var partial = new S50SupplyReceipts();
        var partialStation = UUID.randomUUID();
        var fullStack = namedStack.copy();
        fullStack.putInt("Count", 20);
        var fullCargo = new ListTag();
        fullCargo.add(fullStack);
        var remainingStack = fullStack.copy();
        remainingStack.putInt("Count", 7);
        var sevenLeft = new ListTag();
        sevenLeft.add(remainingStack);
        if (!partial.receive(UUID.randomUUID(), partialStation, owner, fullCargo))
            throw new AssertionError("Could not prepare partial cargo fixture");
        var split = partial.reserve(partial.next(partialStation), owner, true, sevenLeft);
        partial = reloadFromDisk(partial);
        partial.resolve(partial.pending(owner), true);
        if (!reloadFromDisk(partial).next(partialStation).stacks().equals(split.remaining()))
            throw new AssertionError("Reloaded partial collection did not preserve the exact remainder");
        for (int index = 0; index < 16; index++) {
            if (!reloaded.receive(UUID.randomUUID(), station, owner, retryCargo))
                throw new AssertionError("Station delivery capacity was exhausted too early");
        }
        if (reloaded.receive(UUID.randomUUID(), station, owner, retryCargo))
            throw new AssertionError("Overfull station accepted S-50 cargo");
    }

    private static S50SupplyReceipts reloadFromDisk(S50SupplyReceipts original) {
        try {
            var directory = Files.createTempDirectory("astra-s50-claim-");
            var file = directory.resolve("receipts.dat");
            try {
                S50SupplyStorage.write(file, original.save(new CompoundTag()));
                try (var input = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
                    var restored = new S50SupplyReceipts();
                    restored.load(net.minecraft.nbt.NbtIo.read(input));
                    return restored;
                }
            } finally {
                Files.deleteIfExists(file);
                Files.deleteIfExists(directory);
            }
        } catch (IOException error) {
            throw new AssertionError("Could not open the durable S-50 snapshot", error);
        }
    }

}
