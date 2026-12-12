package cn.minerealms.ImmersiveAstra.core.resource;

/** Server-thread ground inputs. Each operation consumes and returns the actual delivered amount. */
public interface GroundResourcePort {
    int extractFuel(int requestedMb);

    int extractOxidizer(int requestedMb);

    long extractEnergy(long requestedEu);
}
