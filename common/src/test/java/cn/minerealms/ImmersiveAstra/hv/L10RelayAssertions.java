package cn.minerealms.ImmersiveAstra.hv;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;

public final class L10RelayAssertions {
    private L10RelayAssertions() {}

    public static void main(String[] args) {
        L10FlightAssertions.verify();
        verify();
        System.out.println("L10 RELAY ASSERTIONS PASS loaded flight, expiry, service, two reloads and signal continuity");
    }

    public static void verify() {
        var flight = UUID.randomUUID();
        var operator = UUID.randomUUID();
        var other = UUID.randomUUID();
        var site = new BlockPos(32, 95, -53);
        long start = 10;
        long first = start + L10RelayLedger.SIGNAL_PERIOD;
        long expiry = start + L10RelayLedger.SERVICE_INTERVAL;
        long service = expiry + L10RelayLedger.SERVICE_INTERVAL;
        long signals = L10RelayLedger.SERVICE_INTERVAL / L10RelayLedger.SIGNAL_PERIOD;

        var staged = new L10RelayLedger();
        check(staged.deploy(flight, operator, site, start), "flight first deploys relay");
        var deployed = restart(staged);
        check(!deployed.deploy(flight, other, BlockPos.ZERO, start + 1), "restored flight cannot deploy twice");
        var relay = deployed.get(flight);
        check(deployed.entries().size() == 1 && operator.equals(relay.owner()) && site.equals(relay.station()),
                "restore keeps the same relay, owner and launch site");
        check(relay.active(first - 1) && relay.signals(first - 1) == 0 && relay.signals(first) == 1,
                "first transmission occurs at exactly one signal period");
        check(relay.active(expiry - 1) && relay.signals(expiry - 1) == signals - 1
                        && !relay.active(expiry) && relay.signals(expiry) == signals,
                "relay stops sending at exactly the service deadline");
        var expired = restart(deployed);
        relay = expired.get(flight);
        check(!relay.active(service) && relay.signals(service) == signals,
                "offline relay remains expired after restart and accrues no new signals");

        expired.service(relay, service);
        var maintained = restart(expired);
        relay = maintained.get(flight);
        check(relay.active(service) && relay.signals(service) == signals
                        && relay.signals(service + L10RelayLedger.SIGNAL_PERIOD - 1) == signals
                        && relay.signals(service + L10RelayLedger.SIGNAL_PERIOD) == signals + 1,
                "saved maintenance resumes the cycle without adding downtime to the signal counter");
        long renewedExpiry = service + L10RelayLedger.SERVICE_INTERVAL;
        check(!relay.active(renewedExpiry) && relay.signals(renewedExpiry) == signals * 2,
                "renewed relay expires on the next interval");
    }

    private static L10RelayLedger restart(L10RelayLedger ledger) {
        try {
            var snapshot = new ByteArrayOutputStream();
            try (var out = new DataOutputStream(snapshot)) {
                NbtIo.write(ledger.save(new CompoundTag()), out);
            }
            var recovered = new L10RelayLedger();
            try (var in = new DataInputStream(new ByteArrayInputStream(snapshot.toByteArray()))) {
                recovered.load(NbtIo.read(in));
            }
            return recovered;
        } catch (IOException error) {
            throw new AssertionError("Could not reload the encoded satellite ledger", error);
        }
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new AssertionError(reason);
    }
}
