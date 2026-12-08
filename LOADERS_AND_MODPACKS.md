# Loaders, uploaded mods and modpacks — 0.4.0

## Official loaders

Create an instance using its official Minecraft version and an available Vanilla, Fabric, Forge, NeoForge or Quilt choice. The release picker is scoped to Minecraft. Missing releases and failed metadata services are disabled with a reason. Changing Minecraft resets the previous loader selection.

Fabric and Quilt use their official profile metadata. Forge and NeoForge use checksummed official installer JARs, their version/install manifests and the included official Java processors. The launcher downloads and verifies libraries and Minecraft mappings before running processors, supplies arguments without a shell, validates declared processor outputs and generated profiles, and installs from a private stage. Shared libraries publish through atomic replacement. Uploaded installers and start scripts are never executed. Official processor runtime/log limits, cooperative cancellation and Java selection use native task controls.

Forge clients before Minecraft 1.13 are unavailable. Forge Local Hosting before Minecraft 1.17 is disabled because its older server entry point is not implemented. Installer recipes requiring unsupported mapping-conversion semantics fail with an actionable release-selection error. A loader listed upstream does not establish compatibility with every mod. Tested combinations and the difference between preparation and gameplay are recorded in V0.4_VERIFICATION.md.

Primary metadata: [Fabric](https://meta.fabricmc.net/), [Quilt](https://meta.quiltmc.org/), [Forge](https://files.minecraftforge.net/), [NeoForge Maven](https://maven.neoforged.net/releases/). Minecraft downloads remain on Mojang's official sources.

## Upload a mod

Use Discover → Upload Mods/Modpacks, the instance's local-mod import action, or drop a supported file on the launcher. A JAR targets the selected stopped instance. The launcher reads Fabric/Quilt JSON, Forge/NeoForge TOML and bounded nested metadata without executing the JAR. The review shows filename, mod IDs, versions, loader, known Minecraft constraints, warnings and errors.

Known incompatible Minecraft or loader families and duplicate filenames/IDs block installation. Unknown compatibility requires explicit trust. A review is bound to the upload's SHA-256, and import re-inspects its private copy. A changed file must be reviewed again. A pre-import snapshot and post-import dependency scan allow rollback on failure. The original upload and worlds are retained.

## Upload a pack

Supported layouts include general ZIP content, a single wrapper folder, Modrinth `modrinth.index.json`, CurseForge-style `manifest.json`, and SPUDZWARE export metadata. Approved content includes `mods`, `config`, `defaultconfigs`, `resourcepacks`, `shaderpacks`, `kubejs`, `scripts` and `options.txt`. Unknown Minecraft or loader choices require a deliberate selection and confirmation. Known manifest versions stay locked. Uploaded start scripts are ignored with a warning; executable content outside accepted mod JARs is rejected.

Every archive is checked before extraction: traversal, absolute or Windows-reserved names, case-colliding duplicates, file/directory collisions, symlinks, special files, oversized entries, excessive entry counts and suspicious expansion ratios are rejected. Extraction creates only approved files in an owned temporary stage and checks ZIP content and declared sizes. Imports are limited to 50,000 entries, 4 GiB archive/expanded content and 512 MiB per file.

Modrinth files use the declared SHA-1/SHA-512 and allowed original download sources, with bounded mirror fallback. Client/server environment flags select applicable content. Override collisions are rejected. No CurseForge API key or authorized file source was provided: required unresolved `projectID` / `fileID` references are reported exactly and block import. The launcher does not scrape, invent a download URL or label a partial required pack complete. A complete general ZIP with permitted local files can be reviewed instead.

New client packs install the matching game, loader, assets and libraries in staging and scan mods before the instance becomes ready. Failure removes only that new stage/instance UUID. An original upload is not moved or deleted.

## Update an imported pack

Open the imported instance → Update imported pack. Review removed owned files and configuration replacements and confirm Back up & update pack. Minecraft and loader-family changes require a new instance; a compatible loader-release update can be staged.

The ownership inventory records SHA-256 per imported content file. Files removed by the new pack are removed only if they still match their old owned hash; modified removed files and unrelated additions are retained. An unrelated file is not silently overwritten. Modified configurations identified as replacements require review. Existing worlds are backed up when present, and a configuration/mod/profile snapshot is created before commit. Content and metadata switch through a rollback-capable transaction; backup recovery is retained if rollback itself fails. Worlds and screenshots are not replaced by pack overrides.

Pack snapshots include the matched loader profile and inventory so restoration can return to an earlier loader release in the same Minecraft/family. Existing playtime and world data remain local.

## Export and sharing

| Format | Content and requirements |
|---|---|
| Modrinth `.mrpack` | Original verified provider references and approved configuration; unreferenced local binaries block a misleading complete export |
| ZIP with references | Provider references, approved configuration and exact missing-file list for unavailable local references |
| ZIP with local files | Requires explicit confirmation that you may redistribute the selected binaries; includes permitted mod/resource/shader files |

Exports omit worlds, screenshots, accounts, credential stores, native libraries, installer caches and launcher state. Private-named configuration and values containing credential keys, authorization headers, bearer tokens or JWTs are excluded and reported. Nontext or oversized configuration is omitted. This filter is conservative, not a license decision or a substitute for reviewing configuration before sharing. Provider URLs with query/fragment credentials are not exported. Final ZIP content is CRC-checked before publishing the file.

## Server packs

Servers → Local Hosting → Upload server modpack applies the same review and SHA-256 binding with a server content plan. Known client-only files and unsupported client environment entries are omitted. Server-only overrides and required server dependencies are considered. Unknown client-only status is warned; mixed packs may need manual source correction. The launcher prepares a controlled official server loader before registering the new route. Creation does not accept the EULA or start a server. Use the exact matching Minecraft, loader and pack version on clients before joining. See LOCAL_HOSTING.md.
