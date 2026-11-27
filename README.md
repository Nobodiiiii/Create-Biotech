# Create: Biotech

[English](README.md) · [中文](README.zh-CN.md) · [Player Intro](docs/INTRODUCTION.md) · [玩家介绍](docs/INTRODUCTION.zh-CN.md)

A Minecraft 1.21.1 NeoForge addon based on [Create](https://www.curseforge.com/minecraft/mc-mods/create), focused on bringing mobs and biological materials directly into Create's existing kinetic, logistics, processing, and contraption systems. It covers creature capture and packaging, bionic surgery with data-driven donor traits, Devourers, specialty belts, biological generators, cross-dimensional Shulker and Allay logistics, experience and enchanting machinery, Ghast Hot Air Balloons, and the plumbing needed to connect living creatures to basins, contraptions, funnels, stock networks, JEI, Jade, and KubeJS.

This README is mainly for contributors and AI coding agents. If you want a player-facing overview first, read [docs/INTRODUCTION.md](docs/INTRODUCTION.md).

---

## Build environment

| Field | Value |
| --- | --- |
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1.234 (range `[21.1.219,)`, via `net.neoforged.moddev`) |
| Java | 21 |
| Mod id / version | `create_biotech` / see [gradle.properties](gradle.properties) |
| Hard deps | Create 6.0.10 (`[6.0.10,6.0.12)`), Ponderer Lib 0.1.1 (external on CurseForge, embedded on Modrinth); Registrate, Flywheel and Ponder supplied by Create; `sable-companion` embedded via JarJar |
| Soft deps | JEI, Jade, KubeJS, Sable (plus optional Alternate Current redstone compat) |
| Mixin configs | [create_biotech.mixins.json](src/main/resources/create_biotech.mixins.json), [create_biotech_sable.mixins.json](src/main/resources/create_biotech_sable.mixins.json), [create_biotech_alternate_current.mixins.json](src/main/resources/create_biotech_alternate_current.mixins.json) |
| Mappings | Parchment 2024.11.17 |

```bash
./gradlew build                     # build the dev jar and stage CurseForge / Modrinth release jars
./gradlew syncQuickPlayMods         # resolve and stage runtime mods from Maven
./gradlew runClient                 # launch dev client
./gradlew runServer                 # launch dev server
./gradlew runData                   # regenerate datagen output
./gradlew quickPlayClient -Pinstance=<name>   # build + copy + launch external instance via test.py
./gradlew quickPlaySmoke -Pinstance=<name>    # enter a world, verify the log marker, then stop the client
```

Ponderer Lib and the development editor are resolved from Modrinth Maven using pinned NeoForge version IDs; no local `libs/` or sibling checkout is needed. `build` stages the CurseForge distribution in `build/release/curseforge/` and the Modrinth distribution in `build/release/modrinth/`. The ordinary `build/libs/` JAR uses an external Lib for development. See [the dependency and release guide](docs/releasing.zh-CN.md) for dry runs, `publish.py`, and the three manual GitHub Actions workflows.

## Repository layout

```
src/main/java/com/nobodiiiii/createbiotech/
  CreateBiotech.java        # @Mod entrypoint, wires registries, reload listeners, and event buses
  api/                      # public Java extension APIs for bionic traits, gameplay behaviors, and stat formulas
  registry/                 # CBBlocks, CBItems, CBFluids, CBEntityTypes, CBConfigs, CBCreativeModeTabs, etc. (NeoForge DeferredRegister)
  content/                  # grouped by feature (surgery, capturenet, slimemimic, allay, buttercat, slimebelt, ghasthotairballoon, …)
  entity/                   # DevourerEntity, SlimeBionicEntity, PlayerMimicEntity, bionic AI & trait evaluation
  client/                   # client-only renderers, particles, GUI hooks
  network/                  # CBPackets and NeoForge payload definitions
  mixin/                    # Create, vanilla, Sable, and Alternate Current mixins (see mixins.json files)
  compat/                   # JEI, Jade, and KubeJS integration
  data/                     # NeoForge data generators
  ponder/, ponderext/       # Ponder scene registration, categories, and runtime extensions
  foundation/, infrastructure/   # shared utilities, multiblock lifecycle, GUIs, and contraption helpers

src/main/resources/
  assets/create_biotech/    # models, textures, shaders, lang (en_us.json, zh_cn.json), ponder
  data/                     # recipes, tags, advancements, bionic trait & head data (hand-written + datagen)
  create_biotech*.mixins.json

src/main/templates/META-INF/neoforge.mods.toml   # mod metadata, templated from gradle.properties
docs/                       # player guides, surgery/trait specs, extension docs, compat & release guides
ref/                        # versioned local reference sources (ref/1.21.1/Create, JustEnoughItems, etc.; indexed in ref/SOURCES.md)
run/                        # dev runtime (worlds, configs, logs)
tools/, test.py, publish.py # asset/maintenance scripts, quickPlay runner, dual-platform release uploader
```

## Working conventions

By default, follow these conventions (see also [AGENTS.md](AGENTS.md)):

1. **`ref/1.21.1/Create/` and `ref/1.21.1/JustEnoughItems/` are the authoritative local sources for Create and JEI.** Check [ref/SOURCES.md](ref/SOURCES.md) for exact versions and caveats, and search with `rg` before touching integration code. Do **not** decompile jars or fetch upstream from the web unless needed per [AGENTS.md](AGENTS.md) or explicitly requested (note that Create Phantom code is referenced online only).
2. **Registration goes through NeoForge `DeferredRegister` in `registry/CB*.java`.** Add new blocks, items, fluids, entities, menus, data components, display sources/targets, and config sections to the matching `CB*.java` registry class rather than reinventing the wiring.
3. **Feature code lives in one package under `content/`.** Keep a feature's block, block entity, renderer, item, and handlers together. Bionic entities and trait evaluation live under `entity/`, public extension contracts under `api/`, and cross-feature plumbing under `foundation/` or `infrastructure/`.
4. **Behaviour changes to Create, vanilla, or optional mods are done through mixins.** Register every new mixin in the matching `create_biotech*.mixins.json`; place client-only mixins in the `client` list and follow the mixin mapping and verification rules in [AGENTS.md](AGENTS.md).
5. **Lang keys are bilingual.** Every new key needs both `en_us.json` and `zh_cn.json` entries.
6. **Preserve surgical save compatibility.** Changes to surgical-table or bionic-creature persistence must update [docs/surgical-save-compatibility.zh-CN.md](docs/surgical-save-compatibility.zh-CN.md) and maintain one-time load migrations in `SurgicalReleaseMigration`.

## Key systems at a glance

- **Capture, packaging, and living processing** (`cardboardbox/`, `capturenet/`, `biopackager/`, `processing/basin/`, `slimearmor/`, `bouncing/`) — Small and Large Cardboard Boxes, six Capture Net tiers with struggle timers and lethal auto-boxing, Powered Capture Nets converted from Mechanical Arms, Bio Packagers with Create logistics/stock-network integration for boxed creatures, Basin small-slime processing, Living Mechanisms, Slime Suit, and the Bouncing effect.
- **Mimics, bionic surgery, traits, and Devourers** (`petridish/`, `surgery/`, `slimemimic/`, `possession/`, `entity/`, `api/bionic/`) — Petri Dish mimic and Player Mimic cultivation, multi-block Surgical Tables, placeable Surgical Kits, five joint types (`neck`, `shoulder`, `elbow`, `hip`, `knee`), volume-driven base stats and posture-aware melee sectors, 66+ data-driven donor traits with JEI reverse lookup and Echo Shard possession, naturally spawning Devourers with heritable Devour tissue, plus data-pack, KubeJS, and Java extension APIs.
- **Biological power, heat, and transmission** (`powerbelt/`, `fixedcarrotfishingrod/`, `buttercat/`, `magmacubeburner/`, `automaticfishreleasemachine/`, `universaljoint/`, `slimeclutch/`, `boneratchet/`, `schrodingerscat/`) — Power Belts, Butter Cat Engines with Cream/Butter/Super Butter/Rotation mechanics, lava-fueled Magma Cube Burners, salmon waterwheel (Boundless Merit Fully Automatic Fish Release Machine), breakable/repairable Slime Universal Joints and Half Shafts, Slime Clutches, Bone Ratchets, and Schrodinger's Cat.
- **Specialty belts and cross-dimensional logistics** (`slimebelt/`, `magmabelt/`, `beltsurface/`, `shulkerpackager/`, `shulkerteleporter/`, `allay/`, `wirelessterminal/`) — wall-climbing and upside-down Slime Belts, smelting Magma Cube Belts, multi-target Shulker Packagers, address-based Shulker Teleport Stations powered by Teleportation Fluid, cross-dimensional Cargo Allay Stations and Allay Couriers (`@player` and wildcard routing), and unlimited-range Ender Wireless Terminals.
- **Processing, enchanting, contraptions, and gadgets** (`spiderassemblytable/`, `creeperblastchamber/`, `explosionproofitemvault/`, `experience/`, `squidprinter/`, `evokerenchantingchamber/`, `ghasthotairballoon/`, `bufferpad/`, `smartglue/`, `sonicdogcannon/`, `dingdongchicken/`, `decoration/`, `tablecloth/`) — eight-legged Spider Assembly Tables, Creeper Blast Chambers and blast-proof infrastructure, standard-fluid Experience Pumps and Budding Experience clusters, customizable Squid Printers, Evoker Enchanting Chambers, Ghast Hot Air Balloons with Ghast Helms and Buffer Pads (plus optional Sable subspace support), upgradable Big Dog Sonic Cannons, Ding-Dong Chickens, and Asurine/Biotech materials and decor.
- **Fluids** (`fluid/`, `buttercat/fluid/`, `registry/CBFluids.java`) — Liquid Living Slime (with Bottle of Liquid Living Slime), virtual Experience fluid, Teleportation Fluid (extracted from Nether Portals), and Cream.
- **Work-in-progress & experimental modules** (`slimemimic/` Greenprints, `giantfrog/`, `frogportal/`, `slimeculturechamber/`, `biocomputing/`, `endermanstockkeeper/`, `honeycombgauge/`) — Greenprints and the Greenprint Table (`.nbt` mimic snapshots), Giant Frogs and pocket stomach interiors, plus in-development blocks not yet exposed in survival progression (Slime Culture Chamber, Biocomputer, Enderman Stock Keeper, Honeycomb Gauge Cluster).

Open [src/main/java/com/nobodiiiii/createbiotech/content/](src/main/java/com/nobodiiiii/createbiotech/content/) and the folder names will quickly lead you to the matching feature.

## Full gameplay

For players, the complete system-by-system guide lives in [docs/INTRODUCTION.md](docs/INTRODUCTION.md) ([中文](docs/INTRODUCTION.zh-CN.md)). In short, gameplay progresses across six interconnected loops:

1. **Capture & living materials** — Capture wild mobs with Cardboard Boxes or tiered Capture Nets (or automate it with a Powered Capture Net over a Bio Packager wired into Create's stock network), process small slimes in Basins into Liquid Living Slime and Living Mechanisms, and craft Asurine/Graphite/Biotech casing materials.
2. **Mimics, surgery & bionic creatures** — Cultivate donor or player mimics in a Petri Dish, dissect and recombine parts with joints on a Surgical Table using a Surgical Kit, inspect form-driven stats and donor traits in JEI and box tooltips, hunt or harvest Devourers for the Devour trait, or possess mimics with an Echo Shard. Detailed rules: [docs/surgery-and-bionic-creatures.md](docs/surgery-and-bionic-creatures.md), [docs/bionic-traits-reference.zh-CN.md](docs/bionic-traits-reference.zh-CN.md), [docs/bionic-gameplay-extension.zh-CN.md](docs/bionic-gameplay-extension.zh-CN.md), [docs/bionic-base-stats-extension.zh-CN.md](docs/bionic-base-stats-extension.zh-CN.md).
3. **Bio power, heat & transmission** — Generate stress via Power Belts, Butter Cat Engines, or the salmon waterwheel; heat setups with Magma Cube Burners; route power and redstone with Slime Universal Joints, Slime Clutches, Bone Ratchets, and Schrodinger's Cat.
4. **Specialty belts & bio logistics** — Move items along walls, ceilings, or smelting lines with Slime and Magma Cube Belts; route packages, items, and creatures via Shulker Packagers, Teleportation-Fluid-powered Shulker Teleport Stations, Allay Couriers, and Ender Wireless Terminals.
5. **Factory processing, blasting & enchanting** — Compact sequenced assembly into a Spider Assembly Table, run bulk crushing and implosions in a Creeper Blast Chamber, and build a closed-loop experience and enchanting line with Experience Pumps, Budding Experience, Squid Printers, and Evoker Enchanting Chambers.
6. **Flying contraptions, gear & WIP** — Fly mobile bases beneath Ghast Hot Air Balloons with Smart Super Glue and Buffer Pads, gear up with the Big Dog Sonic Cannon, Ding-Dong Chicken, and Slime Suit, or experiment with creative WIP systems like Greenprints and Giant Frogs.

## License

This repository is not license-uniform.

Original code is MIT, original Create: Biotech assets are generally All Rights Reserved, and the repository also includes adapted material from `SylviaX-390/createbuttercat` under MIT. See [LICENSE.md](LICENSE.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
