# Celestial data provenance

## JPL DE430

- Included file: `forge-1.20.1-47.4.29-mdk/src/main/resources/data/immersiveastra/celestial/de430/lnxp1990.430`
- Size: 7,459,904 bytes.
- SHA-256: `ba8eb46bc7ac6af0b9d1dd7b3f8f5ab072ad921d01e80d1f15ce2ec4c750f036`.
- Producer: NASA Jet Propulsion Laboratory, DE430 planetary/lunar ephemeris. Data file, not copied Orekit implementation.
- Downloaded unchanged from the Orekit example-data mirror [eSpace-epfl/orekit-data](https://github.com/eSpace-epfl/orekit-data/blob/71f2a2093011ca12107facb07b48e37436746b55/DE-430-ephemerides/lnxp1990.430), pinned commit `71f2a2093011ca12107facb07b48e37436746b55`.
- Mirror [README](https://github.com/eSpace-epfl/orekit-data/blob/71f2a2093011ca12107facb07b48e37436746b55/README.md) identifies the data interval as 1990 through 2069. Application bounds are 1990-01-01 TT inclusive to 2070-01-01 TT exclusive; numerical assertions also read near both boundaries.
- The upstream Orekit GitLab data page was inaccessible during this batch; the mirror is the actual download source. Runtime verifies the byte hash before loading. It never downloads ephemerides or uses stale wall-clock dates.
- [JPL ephemeris documentation](https://ssd.jpl.nasa.gov/planets/eph_export.html) describes the underlying product. No NASA/JPL endorsement is implied.

Positions, GM and IAU body orientation are evaluated by the already bundled Apache-2.0 Orekit 12.2.1 implementation. The new service owns a separate data context; it does not change the existing rocket navigation context. It uses J2000 TT plus elapsed SI seconds and does not require UTC leap-second or IERS Earth-orientation files. Earth orientation here is Orekit's IAU model, not a claim of current sub-arcsecond terrestrial EOP accuracy.

## Body/star parameters and assumptions

The versioned bundled catalog `data/immersiveastra/celestial/bodies.json` records the physical-parameter source per body. Solar radius/luminosity use nominal values. Mean planetary radii are spherical visualization/occultation approximations, rather than terrain ellipsoids.

Proxima Centauri b has an explicitly estimated circular Kepler model. Its radius, GM, phase, orbital plane, synchronous rotation and terrestrial atmosphere are gameplay hypotheses. The host star's radius/luminosity are declared model inputs. These assumptions must remain visible in server observations; they must not be presented as measurements or applied to unknown third-party bodies. Black holes have no ordinary-body fallback.

This batch does not import GTOCore/GTNN/GTCA source or textures. Their existing provenance requirements in document 24 still apply to future imports.
