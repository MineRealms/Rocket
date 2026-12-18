# Vehicle Integration Status (Historical Handoff)

The compile-only handoff below is superseded by [current runtime status and TODO](12-crewed-runtime-status.md), updated 2026-12-07. Orekit packaging, Mixin integration and Y8000 vehicle transfer are implemented; the offline release build now passes. The historical remaining-work and build-failure statements below are no longer current. Use the linked status document for open capsule, performance, exhaust and validation issues.

The new vehicle sources are implemented. Entry points in IA already reference RocketRegistry.register and RocketNetwork.register.

Remaining root integration:

- Add org.orekit:orekit:12.2.1 from Maven Central and include its transitive Hipparchus dependencies in development and the production distribution. Direct jars are available in ignored .local-cache for verification.
- Add rocketmod.vehicle.mixins.json to the MixinConfigs manifest and development mixin setup. This config loads client.rocket.RocketCameraMixin for the rigid cabin eye offset.
- Scope both client and server IP stopRiding/startRiding operations using RocketEvents.withAuthorizedDismount(rocket, operation). setTransferHeld only freezes simulation and seats the driver; it never grants dismount permission.
- RocketEntity implements FlightVehicle. flightId and driver ID are synced as well as saved, canCrossBoundary is side safe, and getDeltaMovement remains the standard entity motion interface.
- Run the shared build and in-game transfer/visual checks. The agent did not open a client.

Verification completed:

- Isolated compilation of all new vehicle/client/network sources against mapped Minecraft/Forge plus Orekit 12.2.1 succeeds with Java release 17. Only IA.MODID and Config.flightTransitionAltitude were represented by compile-only stubs because the shared Gradle cache failed before compilation.
- Actual Orekit coast at 350 km retains a safe orbit: periapsis 349999.90 m after 60 s.
- Actual Orekit ConstantThrustManeuver at 2.5 m/s2 retrograde for 50 s lowers periapsis to -77694.21 m.
- Final asset triangles have outward winding matching normals: 106606 positive, zero negative or degenerate at inspection.
- Shared gradlew compileJava --offline currently fails before Java compilation: Forge mavenizer userdev ZIP reports zip END header not found. The isolated compiler is .local-cache/VehicleCompile.java and its output is .local-cache/vehicle-compile.

Usable commands: /ia op flight site, /ia op flight board, /ia flight launch, /ia flight cabin, /ia flight seat, /ia flight return, /ia op flight test coast|orbit|reentry|chutes|landed. Site, board and test require permission level 2. R opens instruments, G is the rebindable three-second egress key, Z/X roll. Right-click the launch platform to ride its moving elevator to the capsule; /ia op flight board is a direct boarding shortcut. The launch-site command creates invisible collision blocks under the authored crew walkway.

All mission phases are server controlled. Stage debris remains visible for three minutes. Ascent is a compressed programmed guidance profile with separate SI navigation; Orekit handles coast and finite SPS burns. Reentry currently uses a simplified atmospheric heating/deceleration envelope and the final parachute sequence.
