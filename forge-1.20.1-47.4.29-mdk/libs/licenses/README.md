# Third-party development artifacts

All JARs retain their original contents. `../bundle.json` lists each artifact's
declared license, exact hash and source. Notices embedded in the archives are
also copied into the per-artifact directories here; Pollution and GTNN source
notices are retained separately. GCYR's LGPL text is in `../GCYR-LICENSE`.

This is a development dependency snapshot, not a relicensing grant or a claim
that all third-party components share Immersive Astra's license. In particular:

- TC4R and Astral Sorcery declare All Rights Reserved.
- Tainted Magic declares `See NOTICE.md`; that notice was not included in the
  supplied release archive. Its metadata is preserved, not replaced with a grant.
- Thaumic Tinkerer/Patchouli/Jade declare noncommercial share-alike licenses.
- Pollution and GTNN declare AGPL; source references and local build provenance
  are recorded in the manifest. Their notices must accompany redistribution.
- For local-only supplied artifacts, `source.localArtifact`/`localDistribution`
  records the actual origin; it does not invent an upstream release URL.

RocketFlow_ROCKET is based on Complementary Unbound r5.3 by EminGT /
Complementary Development: https://www.complementary.dev/ . The shader ZIP
retains the original, unmodified `License.txt` and local modification notes.
RocketFlow/AssimpLoader/Astra extensions and any issues they introduce are the
responsibility of this development project, not Complementary Development.

Mod JARs, mod assets and this shader ZIP are not embedded in the final
`immersiveastra-1.0.0.jar`. Packaging here does not replace the need to check
third-party redistribution terms before publishing a general-purpose modpack.
