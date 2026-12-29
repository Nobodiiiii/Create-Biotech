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
4. Stop sneaking and right-click the joint block on the machine. Open **Physical limb** in the lower panel and choose **Shoulder**. Optionally add **Hammer swing** from **Presets**. Click the check mark or press Ctrl+S to save the joint type and program together.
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

An elbow or knee directly on the torso works as a programmable hinge on one axis. It adds no attacking arm or walking leg. To make a segmented limb, glue the second socket to the first. The second machine connects at the far end of the first machine. For example, choose Shoulder for the upper arm and Elbow for the forearm. An intermediate **Attach only** mount passes the parent’s restrictions to the next socket.

You can choose a type before mounting. If you move the socket, unavailable types appear dimmed. An incompatible saved choice temporarily acts as **Attach only**. Restore a compatible mounting point or choose an available type and save.

### Build walking legs

Glue one socket to each side of the lower torso. Attach a separate Sable body to each socket with the green pad facing the creature and the sole facing the ground. Right-click each joint block, select **Hip** under **Physical limb** and save. To add lower legs, glue a second socket to each hip socket and choose **Knee** on each lower leg. Each hip and its knee share a stride.

Start with empty programs and give the creature a movement target. The legs can start a stride even when the organic body is off the ground. One foot lifts while the other pushes back. Autonomous walkers with entirely mechanical legs need traction to move. Swinging in midair supplies no thrust. Ground support counts for program conditions, and bracing against a wall can push the creature back. The body shifts its weight toward a planted foot and tries to right itself after a fall if it can find support. A heavy arm can tip the creature over. If the feet move without making progress, check their reach, clearance and drive power.

### Program the drive

Right-click the joint to open the same free-form canvas as the biocomputer. Drag an event hat anywhere, snap commands below it and drop values, operators and sensors into their sockets. Drag on empty space to select, middle-drag to pan, scroll to zoom and right-click for the context menu. Use Ctrl+C/V, Ctrl+Z/Y and Ctrl+S for copy/paste, undo/redo and save. The lower panel previews events and redstone signals or inserts preset scripts.

For example, place an if block under the shoulder event. Compare the redstone input with 7 using the greater-than operator. Inside that branch, add pitch equal to the input times 3. Signal 7 leaves the arm at its native pose. Signal 12 adds 36 degrees.

The workspace holds 128 steps plus one free hat, up to 512 nodes including empty sockets and disconnected blocks, and 30 KiB of encoded canvas data. Detached blocks retain their positions without executing. Variables are shared between stacks for the current tick. Legacy event lists load as equivalent stacks.

An empty program keeps the motion generated for the selected physical joint. This is the native motion used by the drive events and blend setting. Attach only can respond to movement, injury, targets and redstone. Matching event stacks run from top to bottom each tick. Angles add up to ±180° per axis. The last blend, power and redstone values win. Zero native blend keeps the pivot attached while you control orientation. Zero drive power lets the joint swing freely around the attached pivot. Wave periods range from 4 to 400 ticks. The four side faces read the strongest redstone input and the foot powers its supporting block.

Try the hammer preset to tilt −30° on windup, raise power to 170% and emit signal 15 at contact, then recover at 75% power. For a servo, set native blend to zero and map side input to 90° pitch. Arm events only run for the selected arm, including on creatures with multiple arms per side.

### Motor control and feedback

The preview uses simulated readings and spends no charge. The **Live** tab samples the running joint every 10 game ticks while you are in reach. You can compare its motion with a draft before saving. The native angles describe what the creature wants to do. Actual angles and rates under **Feedback** come from the physical joint. For example, add a condition to the shoulder event that sends signal 15 only when actual pitch falls below −20°. The tool waits for the arm to move even when something blocks its path.

| Motor block | Effect |
| --- | --- |
| Stiffness, damping and torque limit | Each defaults to 100% and accepts 0–200%. Stiffness pulls toward the target, damping resists oscillation and the torque limit caps motor torque. Zero torque limit or zero power releases the motor. |
| Target pitch, yaw or roll | Set an angle relative to the parent along local X, Y or Z, up to ±180°. Unspecified axes start at the measured angles for this tick. |
| Pitch, yaw or roll rate | Request up to ±720°/s per axis. Other axes default to zero. Joint limits, available torque and load still constrain movement. |
| Hold, release or resume native motion | Holding continuously targets the angles measured when the hold started. Release lets the limb swing. Resuming native motion clears angle offsets and sets blend back to 100%. The last mode chosen in a tick wins. |

Grounding applies to the whole creature. Support applies to this limb alone. Joint force and support force are in newtons. Slip and center of mass speed use blocks per second. Center offsets use blocks relative to the creature. The slip event needs contact and at least 0.2 blocks per second of slip. The tilt event starts when the combined magnitude of body pitch and roll reaches 20°. A separate event detects falls.

- **Plant foot** holds a loaded foot. When it slips, damping rises to 160% and the base emits signal 8.
- **Rotor** requests 90°/s of yaw with redstone power and holds the angle when power stops. Choose a joint that can turn about Y. Elbows and knees have a limited hinge axis.
- **Load limit** sets the torque cap to 65% and sends signal 10 above 100% load. It releases the motor at low charge and sends signal 15 after a breakdown.

### Charge and maintenance

Each joint starts with 100 charge and recovers under light use. Heavy loads, rapid movement and higher power settings increase consumption. Load reflects forces and tracking error. Effort reports how hard the motor worked last tick. Below 20 charge the drive weakens. An empty motor rests until it reaches 15 charge. Released and idle joints recharge faster. Right-click with a **Slimeball** to add 35 charge.

A powered joint accumulates wear after more than 40 consecutive ticks above 100% load. It starts losing strength at 70 wear. At 100 wear the motor stops, but the program can still monitor sensors and output redstone. Right-click with a **Brass Sheet** to remove 40 wear. Only useful repairs and refills consume materials. Charge and wear stay with the block when you pick it up.

### Disconnecting and troubleshooting

If the table reports that an anatomical joint cannot connect directly to a prosthetic socket (`limb_prosthetic`), it leaves the joint item in your inventory. Glue the socket in place, then right-click the machine's joint block and choose **Physical limb**. To add an anatomical joint to a body part that carries a socket, pick a seam between two tissue parts.

When an old pairing first loads, a joint that directly drove a socket supplies its type to the prosthetic block once. The old joint remains on the table for wrench recovery only. Change the type through **Physical limb** from then on.

When a machine splits, the piece carrying the original joint block stays paired with the same limb. Disassembly into stationary blocks preserves the pairing. Reassemble to restore the drive. If two paired joints share one physical body, both drives pause until the machines separate.

Use a wrench to unlink, then sneak-wrench to pick up the programmed joint. The placer and operators can edit it. Boxing retains the pairing while the machine and inventory stay in the world. Cultivation and greenprints copy only the socket. Shoveling the socket, breaking the joint or losing the host to death releases the machine. Keep both ends loaded in the same dimension. Move within 16 blocks to establish or resume a connection. For a segmented limb, also check the parent machine's connection. The host ignores collision and platform motion from its own attached machine. Terrain and other entities still collide. Riding a seat on the attached machine suspends the actuator.

## Greenprints

- Craft an **Empty Greenprint** with paper and green dye. Add a feather to make a **Greenprint and Quill**. Combine a Schematic Table with green dye to make a **Greenprint Table**.
- Hold the Greenprint and Quill in your main hand and right-click a mob or another player. The name field starts with the creature's name, except for “Slime?”, which starts blank. Chinese names are supported. Names can be up to 35 characters long. An empty name uses the default, and duplicate names get `_1`, `_2` and so on.
- Press Enter or click the checkmark to save a local `.nbt` file under `greenprints/` and keep the quill. Click the Greenprint icon to save and convert the held item into a **Greenprint**. Press Esc or click the trash can to cancel.
- Place an Empty Greenprint, a Greenprint and Quill, or an existing Greenprint in the table's left slot. Scroll over the file name to select a file. The upper preview on the left shows the local file. The lower preview shows the Greenprint in the table. Click Refresh after adding or replacing files manually.
- Check the **Donor List** on the right. Carry at least one of each listed species in a Cardboard Box or Capture Net. Missing names appear in red. Long lists move up and split into two columns when space allows. Scroll to see any remaining donors. Creative mode requires no donors.
- For a bionic Greenprint, one donor covers all parts from the same species. A captured mimic counts toward every species that contributed to it. For example, a single mimic made from a creeper and a phantom satisfies both requirements.
- Once you have every donor, click the checkmark to upload and collect the result on the right. You can close the screen during the upload. The server checks your inventory again before writing. If any donors are missing, the item stays in the left slot. You keep all donors.
- Right-click with a finished Greenprint in your main hand to view the creature's original appearance. Scroll over the green area to zoom. Drag with the left mouse button to rotate the model at the current zoom level. Only Greenprints of mimics show a **Donor List** on the right. The viewer skips inventory checks and displays all donor names in white.
- In **Creative mode**, hold a finished Greenprint in your main hand and Shift-right-click to release a copy of the recorded creature. The copy keeps its original mimic state. Aim at a block to place it against that face, or click the air or an entity to release it in front of you. You keep the Greenprint.
- To grow a mimic, insert the reusable Greenprint and an empty Cardboard Box into a **Slime Culture Chamber**, pump in Liquid Living Slime and extract the boxed mimic with a funnel.
- The Large Culture Chamber grows creatures at their natural size. When a creature presses against the walls or roof, its whole body compresses in that direction. Parts closer to the glass or roof flatten more. Engineer's Goggles warn you if the creature will break the chamber. When an oversized creature finishes growing, the walls and roof break without dropping items. The creature stretches out and emerges alive on the base. Funnels cannot extract it. The Greenprint and empty boxes stay in the base. Rebuild the walls and roof to start another cycle.
- Saving a Greenprint records the full mimic model's width, height and depth in `ModelSize`. The chamber breaks if any dimension exceeds 125% of the corresponding interior dimension. Growth animations do not affect this check. The Greenprint Table preserves these measurements. Record the creature again to update its dimensions after a model change or replace an older Greenprint without measurements.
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

With the bionic creature packed into a box, hold `Alt` to expand "Base Values". It lists maximum health, damage (DPS), movement speed, armour, knockback-related values, and how many heads, arms and legs are working. DPS assumes all arms are available under the fixed coordination parameters, excluding intelligence, weapons, enchantments, status effects and the target's position.

For anatomical legs, movement speed depends on ground contact, leg length, knees and the fraction of body volume in the legs. Physical walking also depends on load and traction. Anatomical arms use static shoulder-to-tip length for melee reach. Arm volume and thickness determine base damage and cadence. Additional arms that can engage the current target provide a limited cadence benefit.

### Melee Direction and Cadence

A creature turns toward its target before choosing a ready arm. The mounted upper arm sets the direction of the attack sector. A level arm covers 45° above and below the shoulder, and a hanging arm covers the space from shoulder height down. Intermediate poses interpolate between those angles. Horizontal coverage stays within the forward half of the body. The swing starts within measured arm reach. An anatomical arm checks contact at 1.2 times that reach. An [independent physical arm](#build-a-hammer-arm) must sweep through its target. The direction locks at contact.

Bodies without an attacking arm use slime-style contact damage against their current target after vanilla range and line-of-sight checks. The target's hurt immunity sets the repeat rate.

Both arm types use up to 20 ticks for the full swing and a 5-tick contact window with one damage attempt. Arms recover separately. By default the body waits at least 12 ticks (0.6 seconds) between swings, and extra eligible arms shorten the interval by up to 20%. Each swing starts its cooldown as soon as it begins.

Intelligence uses the highest tier among qualifying heads and defaults to simple when none qualify. By default, a head needs half of the donor's original head volume to contribute. Villager, piglin, and raider families default to advanced, with other recognized donors defaulting to normal. Data packs can set any tier by entity type. Simple creatures use the arm with the highest single-arm DPS, including its held weapon's damage modifier. Normal and advanced creatures choose by arm posture, weapon, availability, and rotation. Normal creatures stop to swing, and advanced creatures swing while pursuing.

See the Chinese handbook for [combat ranges and timing](surgery-and-bionic-creatures.zh-CN.md#近战) and the [trait catalogue](surgery-and-bionic-creatures.zh-CN.md#特性总表).
