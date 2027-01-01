# Surgical Table and Bionic Creature Player Guide

[Chinese handbook](surgery-and-bionic-creatures.zh-CN.md)

The Surgical Table Ponder covers donor placement, cutting and reassembly, joint installation, and inherited traits.

You can use the Surgical Table to take Slime Mimic Creatures apart and reassemble them. Parts can be rearranged and mixed with parts from other creatures; once joints are fitted, the head, arms and legs can move. Pack the finished body into a box and release it to get the bionic creature "Slime?".

The finished creature's attributes, movements, and traits depend on its body parts, their placement, and the joints that connect them.

## Quick Start

1. Insert a Living Mechanism into a **Petri Dish** to scan nearby mobs. Power the dish with redstone to scan nearby players instead. Pump in Liquid Living Slime to grow a Mimic Creature. See the Petri Dish's Ponder scene for a demonstration.
   - The dish can also scan a fully assembled bionic creature. With default settings, keep that same creature nearby until growth finishes. The new creature starts at full health with the same body and joints. Equipment, inventory contents, and ownership stay with the original.
2. Capture the Mimic Creature in a Cardboard Box or Capture Net.
3. Lay out Surgical Tables. Tables that are horizontally adjacent and at the same height join into a single work surface, and a complex body needs a large one.
4. Hold the box or net containing the Mimic Creature and right-click the surface to turn it into parts. This cannot be undone. A Capture Net becomes empty after successful placement.
5. Cut, arrange and glue the parts you need, then fit the joints.
6. Pack the whole body with an empty Cardboard Box, hold `Alt` to inspect its stats, and sneak-right-click to release the result.
7. A finished "Slime?" can also go back on the Surgical Table for further work.

## Prosthetic Joint

Combine one surgical joint, two electron tubes, one bionic mechanism and a brass sheet. Place the brass foot on the machine with its green pad facing the creature. You can program the block before assembly. Physical mounting requires Sable 2.x starting with 2.0.6. A loaded machine with a live connection activates the physical skeleton. Without one the creature moves normally.

### Build a hammer arm

1. Start with a short hammer on its own Sable body. Put the joint at the handle end and prepare a creature on a stationary surgical table.
2. With both hands empty, sneak and right-click the joint. Within 60 seconds, stand within 12 blocks of the joint and right-click a free spot on the table. Selecting the same joint again cancels.
3. Use a wrench to point the green face of the six-pixel socket toward the machine. Glue it to the side of the torso. The socket stays fixed at the position and angle you set on the table. The machine pivots where its joint block meets the socket. **Leave the socket seam free of anatomical joint items.**
4. Stop sneaking and right-click the joint block on the machine with empty hands. Open **Physical limb** in the lower panel and choose **Shoulder**. Optionally add **Hammer swing** from **Presets**. Click the check mark or press Ctrl+S to save the joint type and program together.
5. Box the connected creature and release it near the hammer with space for the machine to approach and align. The machine keeps its mass, gravity and collision. Each physical body accepts one connection. Build separate machines for multiple arms.

When the creature selects this arm to attack, a block on the machine must sweep through the target during the contact window. Each swing can hit once. Each machine contributes up to eight blocks of reach from its pad. Independent physical arms use standard unarmed damage and cadence and cannot hold weapons or other items.

### Choose a physical limb

Right-click the joint block to change its role. The default, **Attach only**, follows the mount without adding a limb or generating its own automatic motion. You can still program the motor and redstone output. Choose **Neck** to turn with the creature's head, **Shoulder** to add an attacking arm, or **Hip** to add a walking leg.

| Socket location | Available choices |
| --- | --- |
| Torso or unmounted block | Attach only, Neck, Shoulder, Hip, Elbow, Knee |
| Anatomical or physical upper arm under a shoulder | Attach only, Elbow |
| Anatomical or physical thigh under a hip | Attach only, Knee |
| Head, forearm or lower leg | Attach only |

Right-click with empty hands to edit the joint. Hold a block to build directly on the face you aim at. An empty main hand lets you place a block from your offhand. The creature yields to its own joint under the crosshair. While holding a block or wrench, you can also target the other blocks on that machine. Terrain and other creatures still obstruct the ray and placement.

An elbow or knee directly on the torso works as a programmable hinge on one axis. It adds no attacking arm or walking leg. To make a segmented limb, glue the second socket to the first. The second machine connects at the far end of the first machine. For example, choose Shoulder for the upper arm and Elbow for the forearm. An intermediate **Attach only** mount passes the parent’s restrictions to the next socket.

You can choose a type before mounting. If you move the socket, unavailable types appear dimmed. An incompatible saved choice temporarily acts as **Attach only**. Restore a compatible mounting point or choose an available type and save.

### Build walking legs

Glue one socket to each side of the lower torso. Attach a separate Sable body to each socket with the green pad facing the creature and the sole facing the ground. Right-click each joint block, select **Hip** under **Physical limb** and save. To add lower legs, glue a second socket to each hip socket and choose **Knee** on each lower leg. Each hip and its knee share a stride.

Leave the programs empty and give the creature a destination on flat ground. Multi-legged creatures coordinate their steps by hip position and shorten their stride on sharp turns or when losing balance. The feet need traction, but the organic body can be off the ground. The creature shifts its weight toward the planted foot and uses ground support to stand up after a fall. Hitting a wall can push it back. If it swings its legs in place, check both hip settings, ground contact and clearance between the feet.

### Program the drive

**Choose a physical limb and save an empty program to start.** The motor adjusts to the machine’s mass, rotational inertia, support and current action. It limits force when blocked. Add a program to customize motion or control redstone.

Right-click the joint to open the same canvas as the biocomputer. **Events** and **Drive** each offer eight blocks. Drag an event hat onto the canvas and snap drive blocks below it. Use the dropdowns on the blocks to change events, axes and modes. Choose readings from **Sensors** and combine them with operators in argument sockets.

To start a tool only after the arm lifts, drag out **On native drive** and choose **On shoulder drive** from its dropdown. Add an if block with the condition **actual pitch < −20°** and put **Set redstone output** with a value of 15 inside the branch. If an obstacle stops the arm short, the tool stays off.

| Goal | Controls |
| --- | --- |
| Adjust native motion | The creature generates native motion for the selected joint. A blend of 100% keeps it all. At 0%, the program controls orientation while the pivot stays attached. Add pitch, yaw or roll, scale the offset with redstone, or use a wave with a period of 4–400 ticks. |
| Set an angle or rate | Target angles are relative to the parent, up to ±180° per axis. Rates go up to ±720°/s per axis. Elbows and knees bend along one axis. |
| Pause or resume | **Hold current joint angles** maintains the pose measured when the hold began. **Release joint** lets it swing freely. **Resume native motion** clears offsets and restores 100% native motion. |
| Control redstone | The four side faces read the strongest signal. The base sends 0–15 to its supporting block. Output returns to zero on ticks without an output command. **When this arm attacks** responds only to that arm. |

Open **Presets** to add scripts to the existing canvas.

| Preset | Effect |
| --- | --- |
| Hammer swing | Adds −30° pitch during windup, then +15° and signal 15 during the strike. The arm recovers automatically. |
| Sentry scan | Sweeps 35° to each side over a 120-tick cycle while idle. Outputs 15 with a target. |
| Redstone servo | Maps input 0–15 to pitch 0–90°. |
| Redstone clutch | Releases the joint with a signal and resumes native motion when the signal stops. |
| Attack relay | Outputs 15 while this arm attacks. |
| Rotor | Turns at 90°/s around the yaw axis with a signal and holds when the signal stops. Choose a joint that allows yaw. |

Preview events and redstone input without moving the machine. **Live** shows the saved program running on the server, including actual joint angles, load, support and redstone input and output. Under **Sensors**, you can also check for slip, body tilt and falls. Grounding applies to the whole creature. Support applies to this part alone.

- Drag on empty space to select, middle-drag to pan, scroll to zoom and right-click for the menu. Use Ctrl+C/V to copy and paste, Ctrl+Z/Y to undo and redo, and Ctrl+S to save.
- Each tick starts with native motion. Matching scripts run from top to bottom. Angle offsets add up. The last mode, blend and redstone settings win. Variables are shared for that tick. Loose blocks stay on the canvas without running.
- Each joint allows 128 steps plus one free event hat. The limit is 512 nodes including empty sockets and loose blocks, and 30 KiB of saved canvas data.

### Disconnecting and troubleshooting

If the table reports that an anatomical joint cannot connect directly to a prosthetic socket (`limb_prosthetic`), it leaves the joint item in your inventory. Glue the socket in place, then right-click the machine's joint block and choose **Physical limb**. To add an anatomical joint to a body part that carries a socket, pick a seam between two tissue parts.

**Upgrading an older world** preserves pairings and physical limb types already saved on the blocks. Old motor programs no longer load. Rebuild any scripts you still need. If an anatomical joint used to drive a socket directly, recover it with a wrench and select the type manually under **Physical limb**.

When a machine splits, the piece carrying the original joint block stays paired with the same limb. Disassembly into stationary blocks preserves the pairing. Reassemble to restore the drive. If two paired joints share one physical body, both drives pause until the machines separate.

Use a wrench to unlink, then sneak-wrench to pick up the programmed joint. The placer and operators can edit it. Boxing retains the pairing while the machine and inventory stay in the world. Cultivation and greenprints copy only the socket. Shoveling the socket, breaking the joint or losing the host to death releases the machine. Keep both ends loaded in the same dimension. Move within 16 blocks to establish or resume a connection. For a segmented limb, also check the parent machine's connection. The host ignores collision and platform motion from its own attached machine. Terrain and other entities still collide. Riding a seat on the attached machine suspends the actuator.

## Greenprints

- Craft an **Empty Greenprint** with paper and lime dye. Add a feather to make a **Greenprint and Quill**. Craft a **Greenprint Table** from 3 wooden slabs and 2 polished andesite; combine a Schematic Table with lime dye to make a Greenprint Table, or a Greenprint Table with light blue dye to convert it back.
- Hold the Greenprint and Quill in your main hand and right-click a mob or another player. The name field starts with the creature's name, except for “Slime?”, which starts blank. Chinese names are supported. Names can be up to 35 characters long. An empty name uses the default, and duplicate names get `_1`, `_2` and so on.
- Press Enter or click the checkmark to save a local `.nbt` file under `greenprints/` and keep the quill. Click the Greenprint icon to save and convert the held item into a **Greenprint**. Press Esc or click the trash can to cancel.
- Place an Empty Greenprint, a Greenprint and Quill, or an existing Greenprint in the table's left slot. Scroll over the file name to select a file. The upper preview on the left shows the local file. The lower preview shows the Greenprint in the table. Click Refresh after adding or replacing files manually.
- Check the **Donor List** on the right. Carry at least one of each listed species in a Cardboard Box or Capture Net. Missing names appear in red. Long lists move up and split into two columns when space allows. Scroll to see any remaining donors. Creative mode requires no donors.
- For a bionic Greenprint, one donor covers all parts from the same species. A captured mimic counts toward every species that contributed to it. For example, a single mimic made from a creeper and a phantom satisfies both requirements.
- Once you have every donor, click the checkmark to upload and collect the result on the right. You can close the screen during the upload. The server checks your inventory again before writing. If any donors are missing, the item stays in the left slot. You keep all donors.
- Hover over a finished Greenprint and hold `Alt` to see the same creature details as on a Cardboard Box. The first line gives the **minimum safe chamber size** in exterior width × height × depth, including the walls, base and roof. A chamber of this size can box the fully grown creature.
- Right-click with a finished Greenprint in your main hand to view the creature's original appearance. Scroll over the green area to zoom. Drag with the left mouse button to rotate the model at the current zoom level. Only Greenprints of mimics show a **Donor List** on the right. The viewer skips inventory checks and displays all donor names in white.
- In **Creative mode**, hold a finished Greenprint in your main hand and Shift-right-click a block or fluid source. The creature appears where a spawn egg would place it and keeps its recorded mimic state. You keep the Greenprint. Clicking the air or an entity won't release a creature.
- **The Culture Chamber Core accepts Greenprints even on its own.** Right-click the highlighted holder with a Greenprint to insert or replace it, or with an empty hand to remove it. The creature preview stays visible during repairs. A funnel attached to the front of the core can insert or extract a Greenprint before or after assembly. Once assembled, only the front face accepts a funnel for Greenprints. The holder takes one sheet, so extract it before sending in another.
- Pump Liquid Living Slime into the assembled chamber to grow a mimic. The Greenprint is reusable. Changing sheets during packing leaves the boxed mimic intact.
- **Every outward face along the four edges of the base is a port except at the corners and the Greenprint stand.** Connect a funnel to supply empty Cardboard Boxes or extract boxed creatures, or a pipe to pump in Liquid Living Slime. The underside of the base has no ports.
- To retrieve unused boxes, sneak-right-click the chamber body with an empty hand, even when the holder is empty. The Greenprint holder cannot dispense boxes.
- **Place one idle Bio Packager anywhere inside the perimeter of the base.** Place the Culture Chamber Core along an edge, away from the corners, with the Greenprint holder facing out. Fill the remaining spaces in the base with Biotech Casings. The hatch always opens at the center of the base. On a 4×4 base, it is centered where the four inner tiles meet.
- Placing a Large Culture Chamber builds a 3×4×3 chamber. To build one of that size by hand, use the only interior space in the 3×3 base for the packager. The base also needs 1 core and 7 Biotech Casings. Build the walls up to the roof with 24 Glass Panes and place 1 more Biotech Casing in the center of the roof.
- Removing a wall or roof block leaves an intact base assembled. The Bio Packager returns to its original position and facing. The remaining walls and roof revert to their original blocks. Removing a base block dismantles the chamber. The inventory stays in the core as long as the core remains in place.
- **Breaking the Culture Chamber Core drops the Greenprint, unused boxes and any boxed mimic separately.** Sneak-wrenching the core also drops its contents. The core item carries no inventory or growth progress.
- Breaking the chamber or removing or replacing its Greenprint kills a growing mimic. Only the parts it has grown break into fragments. If the mimic is fully grown and packing hasn't started, it emerges alive. The same rules apply when a funnel extracts the Greenprint.
- **Keep the Greenprint stand in place to retain the batch.** During repairs, the stand tracks the released mimic, its fragments, slimes and their offspring within the original chamber. The 10-tick delay starts when the last one leaves, even during repairs. The rebuilt chamber checks the new boundaries and can discharge the remaining slimes through its funnels. Breaking the stand clears the record.
- If removing or replacing a Greenprint releases a fully grown mimic, fluid intake and growth pause while it remains inside. You can insert the next Greenprint right away. The chamber waits 10 ticks after the mimic leaves before starting the next cycle.
- **A released adult can still be boxed.** While the chamber is intact and still tracking that creature inside, supply empty boxes and attach an extracting Create Funnel. When the funnel requests extraction, the chamber uses one box from its inventory and captures the creature with its current health and state. You can remove or replace the Greenprint. Other creatures that wander in are ignored.
- If a Greenprint change kills a growing mimic, or the fully grown mimic released by that change dies inside the intact chamber, the same funnels can discharge the resulting slimes. Attach extracting Create Funnels to any box ports along the edges of the base. Once all the slimes have formed, they gather at the hatch, squeeze through and emerge at full size from the funnels. The chamber needs no boxes for this. It divides the batch among available outlets in random order.
- **You can attach the funnel later.** Without an active outlet, slimes appear where the fragments landed. Connecting or reactivating an extracting funnel automatically gathers and releases them. You can also remove them by hand.
- If a slime from the batch dies and splits inside the chamber, its offspring join the same batch. This applies to every generation. You can release them through the funnels or remove them by hand.
- **The chamber waits 10 ticks after the last slime leaves.** Fluid intake and growth pause while any slime from the batch remains inside. The delay starts when the last one exits through a funnel or is removed by hand. Unrelated slimes are left alone and do not delay growth.
- During normal packing, the chamber can start the next cycle 10 ticks after the hatch closes. If the boxed mimic is still in the output slot, the chamber waits until it is removed.
- The Large Culture Chamber grows creatures at their natural size. When a creature presses against the walls or roof, its whole body compresses in that direction. Parts closer to the glass or roof flatten more. Engineer's Goggles warn you if the creature will break the chamber. When an oversized creature finishes growing, the walls and roof break without dropping items. The creature stretches out and emerges alive on the base. The Greenprint and empty boxes stay in the base. After you rebuild the walls and roof, an extracting funnel can box the creature if it still occupies the chamber.
- The quill and chamber use the same resting pose as the Surgical Table. The quill weights each body part by volume to calculate the effective width, height and depth in `ModelSize`. On each axis it divides the span between the 5th and 95th volume percentiles by 0.9, capped at the full model span. Thin antennae and tail tips have little influence, while a uniform box keeps its full dimensions.
- Creatures face the Greenprint holder by default. If the creature is too wide or too long and turning would reduce compression, it turns 90° counterclockwise as seen from above. It stays centered. You can swap the width and depth shown on the Greenprint when building a safe chamber.
- Hover over the Greenprint holder or inspect the core with Engineer's Goggles. Before assembly, both show the minimum safe chamber size. After assembly, both warn about bursting or exceeding the size limit. The chamber compares each of the creature’s dimensions in the chosen orientation with the corresponding interior dimension. Up to 125% on every axis, the creature can be boxed. Above 125% and up to 200%, it breaks the chamber when fully grown. Above 200% on any axis, the holder still accepts and displays the Greenprint. Fluid intake and growth pause until the chamber fits or you change the sheet.
- The chamber displays and compresses the entire model. Growth animations do not affect the check. The Greenprint Table preserves the saved measurements. Use the Greenprint and Quill to record the creature again to update an older file or account for a change in model resources.
- The Greenprint Table sends up to 30 KiB per packet. Single-player games send all packets immediately. In multiplayer, each player sends one packet per tick across all active uploads.
- A finished Greenprint stores the owner and file name. The server stores files under `greenprints/uploaded/<player>/`. Uploading the same name replaces its contents. The file size limit, per-player file count and upload timeout follow Create's schematic settings. The server removes the oldest files when the per-player limit is exceeded. You can upload a local copy again.

## Controls

- While holding the Surgical Kit, hold the kit key (`Alt` by default), move the cursor onto the tool you want, and release the key to switch to it.
- Tools inside the kit only work on a Surgical Table; the matching standalone tools and materials can be used directly as well.
- Aim at a part, seam, joint or tabletop and the screen shows which actions are currently available and which keys they need.
- Powering any Surgical Table of a connected work surface with redstone temporarily shows each part's original creature appearance, which helps identify where it came from; it does not change the assembled result.

## The Tools

> For a tool's exact keys, selection order and current step, follow the on-screen prompt while your crosshair is on a target. The table below only describes what each tool is for.

| Tool | What it does |
| --- |--- |
| Shears | Cut a creature's original seams or the glue joins you added later; also dissolves or detaches a fused combination as a whole. |
| Shovel | Discard the whole connected part you are aiming at and recover some slime balls; can also clear every part intersecting one tabletop. |
| Super Glue / Smart Super Glue | Bond the selected positions of two parts together. Smart Super Glue also lets you nudge the position and tilt before confirming. |
| Honey Bottle | Fuse the entire connected part you are aiming at into one rigid combination, which is handy for building a torso, an arm or a leg segment first. Cutting and joint calculations treat that combination as a single part. |
| Slime Ball | Add a glue seam between two cubes that already touch but are not yet directly connected. |
| Wand of Symmetry | Mirror an existing part across the centre face you pick, following the glue relations already there, and glue it in place; it does not conjure up new parts. |
| Wrench | Remove the joint you are aiming at and recover the joint item. |
| Temporary Cardboard Box | Hold one whole connected part aside, to reposition it or move it to another Surgical Table. |
| Empty Cardboard Box | Pack the whole connected part you are aiming at as a finished creature. Anything left unattached stays on the table. |

Cutting, gluing and honey-fusing normally cost no materials and no kit durability; a server owner can change that rule. Fitting a joint consumes the joint item, which you get back when you remove it.

Anatomical joints decide which tissue parts count as a head, an arm or a leg, and give them the matching abilities and animation. [Physical limbs](#choose-a-physical-limb) have separate controls and do not use these joint slots.

| Joint | Effect and limits |
| --- |--- |
| Neck Joint | Turns the head to follow where the body looks; one body can fit at most one. |
| Shoulder Joint | Marks the moving part as an arm so it joins in on attacks; at most eight. |
| Elbow Joint | Bends the forearm along with the upper arm; it can attach to exactly one shoulder joint. |
| Hip Joint | Marks the moving part as a leg so it joins the gait; at most eight. |
| Knee Joint | Bends the lower leg through each stride; it can attach to exactly one hip joint. |

A first-level joint (neck, shoulder, hip) cannot be chained below another first-level joint, and one moving part cannot be driven by more than one joint. A joint only fits between two parts that are directly connected but not honey-fused into the same combination.

Joints adjust their animation to the shape you actually built.

## How the Finished Stats Are Decided

Base-stat formulas can be customized through data packs, KubeJS, or the Java addon API. Server configuration can change ceilings and anchors while recalibrating the built-in curves. See the [formula and calibration reference](surgery-and-bionic-creatures.zh-CN.md#数值公式) for paths, parameters, and examples.

Maximum health follows the final model's non-overlapping volume, with diminishing gains as the body grows. Movement and attacks follow the finished shape, working joints, and inherited traits.

The default health curve is anchored at 20 health for the standard zombie volume of `0.40625` and 100 health for the complete ravager reference volume of `5.184234619140625`, measured in cubic blocks. It has a minimum of 1 health and approaches a ceiling of 400 as volume increases.

The collision core's horizontal position and width also follow the volume distribution after removing overlap. Duplicate or fully enclosed cubes do not add weight at their location. Arms are excluded from the core, height retains the complete span of non-arm cubes, and thin sheets retain a minimum thickness for collision weighting. Collision-core and health-volume measurements share cuboid preparation and reuse union samples when their selected cubes and thickness rules match.

### Reading the Stats

Craft a **Monocle** with a Golden Sheet, a Glass block, and a String (Golden Sheet and Glass on the top row, String below the Golden Sheet). Right-click to equip it. With Curios installed, you can also place it in the **Head** curio slot to wear it alongside a helmet. Aim at a mob to see the same traits you would see by holding `Alt` over its box. Aiming at any limb shows the whole bionic creature's stats. The Monocle also keeps the goggles' machine readouts.

With the bionic creature packed into a box, hold `Alt` to expand "Base Values". It lists maximum health, damage (DPS), movement speed, armour, knockback-related values, and how many heads, arms and legs are working. DPS assumes all arms are available under the fixed coordination parameters, excluding intelligence, weapons, enchantments, status effects and the target's position.

For anatomical legs, movement speed depends on ground contact, leg length, knees and the fraction of body volume in the legs. Physical walking also depends on load and traction. Anatomical arms use static shoulder-to-tip length for melee reach. Arm volume and thickness determine base damage and cadence. Additional arms that can engage the current target provide a limited cadence benefit.

### Melee Direction and Cadence

A creature turns toward its target before choosing a ready arm. The mounted upper arm sets the direction of the attack sector. A level arm covers 45° above and below the shoulder, and a hanging arm covers the space from shoulder height down. Intermediate poses interpolate between those angles. Horizontal coverage stays within the forward half of the body. The swing starts within measured arm reach. An anatomical arm checks contact at 1.2 times that reach. An [independent physical arm](#build-a-hammer-arm) must sweep through its target. The direction locks at contact.

Bodies without an attacking arm use slime-style contact damage against their current target after vanilla range and line-of-sight checks. The target's hurt immunity sets the repeat rate.

Both arm types use up to 20 ticks for the full swing and a 5-tick contact window with one damage attempt. Arms recover separately. By default the body waits at least 12 ticks (0.6 seconds) between swings, and extra eligible arms shorten the interval by up to 20%. Each swing starts its cooldown as soon as it begins.

Intelligence uses the highest tier among qualifying heads and defaults to simple when none qualify. By default, a head needs half of the donor's original head volume to contribute. Villager, piglin, and raider families default to advanced, with other recognized donors defaulting to normal. Data packs can set any tier by entity type. Simple creatures use the arm with the highest single-arm DPS, including its held weapon's damage modifier. Normal and advanced creatures choose by arm posture, weapon, availability, and rotation. Normal creatures stop to swing, and advanced creatures swing while pursuing.

See the Chinese handbook for [combat ranges and timing](surgery-and-bionic-creatures.zh-CN.md#近战) and the [trait catalogue](surgery-and-bionic-creatures.zh-CN.md#特性总表).
