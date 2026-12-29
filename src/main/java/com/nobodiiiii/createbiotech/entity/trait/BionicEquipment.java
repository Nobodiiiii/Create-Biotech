package com.nobodiiiii.createbiotech.entity.trait;

import com.nobodiiiii.createbiotech.api.bionic.BionicGameplayEvent;
import java.util.*;
import java.util.function.Predicate;
import org.jetbrains.annotations.Nullable;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPose;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.BionicRiding;
import com.nobodiiiii.createbiotech.entity.DevouredPlayer;
import com.nobodiiiii.createbiotech.entity.inventory.BionicCargoMenu;
import com.nobodiiiii.createbiotech.entity.inventory.BionicInventoryContainer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.ContainerSingleItem;

/** Equipment and native passenger slots belong to individual retained cubes. */
public final class BionicEquipment {
	private final Map<SimpleContainer, ItemStack> chestItems = new IdentityHashMap<>();
	private static final Comparator<CombinationMember> ORDER = Comparator.comparingInt(CombinationMember::source)
		.thenComparingInt(CombinationMember::cube);
	private final SlimeBionicEntity entity;
	private final Map<CombinationMember, ItemStack> saddles = new HashMap<>();
	private final Map<CombinationMember, SimpleContainer> chests = new HashMap<>();
	private final Map<UUID, PassengerSeat> passengers = new HashMap<>();
	@Nullable private CompoundTag lastSnapshot;
	@Nullable private SurgicalAssembly weaponCarrierAssembly;
	@Nullable private CombinationMember weaponCarrierAnchor;
	@Nullable private CombinationMember weaponCarrier;

	public record PassengerSeat(CombinationMember carrier, int slot) {}
	private enum SaddleAction { EQUIP, RIDE, INVENTORY }

	/** Stable donor/cube order, shared by every opener until the assembly or box set changes. */
	public final class InventoryView {
		private final SurgicalAssembly assembly = entity.getAssembly();
		private final BionicTraitSet traits = entity.getBionicTraits();
		private final List<CombinationMember> saddleMembers = traits.members(BionicTrait.RIDEABLE).stream()
			.filter(BionicEquipment.this::canSaddle).sorted(ORDER).toList();
		private final List<CombinationMember> chestMembers = chests.keySet().stream().sorted(ORDER).toList();
		private final List<Container> boxes = chestMembers.stream().map(member -> (Container) chests.get(member)).toList();
		private final Container saddleInventory = new BionicInventoryContainer(saddleMembers.stream()
			.map(BionicEquipment.this::saddleInventory).toList());
		private final Container cargoInventory = new BionicInventoryContainer(boxes);
		public List<CombinationMember> saddleMembers() { return saddleMembers; }
		public Container saddles() { return saddleInventory; }
		public Container cargo() { return cargoInventory; }
		public boolean stillValid() {
			if (entity.getAssembly() != assembly || entity.getBionicTraits() != traits || chests.size() != boxes.size()) return false;
			for (int i = 0; i < chestMembers.size(); i++)
				if (chests.get(chestMembers.get(i)) != boxes.get(i)) return false;
			return true;
		}
	}
	public BionicEquipment(SlimeBionicEntity entity) { this.entity = entity; }
	public boolean mayUse(Player player) {
		return entity.getBionicOwnerId() == null ? !entity.getBionicTraits().isTameable()
			: entity.getBionicOwnerId().equals(player.getUUID());
	}
	/** AbstractHorse's inventory access: tame first, and only passengers may open an occupied mount. */
	public boolean mayOpenInventory(Player player) {
		return entity.isAlive() && (!entity.isVehicle() || entity.hasPassenger(player))
			&& (!entity.getBionicTraits().isTameable() || entity.getBionicOwnerId() != null);
	}
	public boolean saddled() { receive(); return !saddles.isEmpty(); }
	public boolean saddled(@Nullable CombinationMember member) { receive(); return saddles.containsKey(member); }
	public boolean hasChest() { receive(); return !chests.isEmpty(); }
	public boolean hasChest(@Nullable CombinationMember member) { receive(); return chests.containsKey(member); }
	public Set<Integer> saddleCubes(int source) {
		receive(); return cubes(saddles.keySet(), source);
	}
	public Set<Integer> chestCubes(int source) {
		receive(); return cubes(chests.keySet(), source);
	}
	private static Set<Integer> cubes(Set<CombinationMember> members, int source) {
		if (members.isEmpty()) return Set.of();
		return members.stream().filter(member -> member.source() == source).map(CombinationMember::cube)
			.collect(java.util.stream.Collectors.toUnmodifiableSet());
	}
	public boolean acceptsSaddle(ItemStack stack) {
		receive();
		return !stack.isEmpty() && entity.getBionicTraits().members(BionicTrait.RIDEABLE).stream()
			.anyMatch(member -> !saddles.containsKey(member) && acceptsMount(member, stack, false));
	}
	public void equipSaddle(ItemStack stack) {
		tryEquipSaddle(stack);
	}
	public boolean tryEquipSaddle(ItemStack stack) {
		if (stack.isEmpty()) return false;
		var member = defaultSaddleCarrier(stack);
		if (member == null) return false;
		equipSaddle(member, stack);
		return true;
	}
	private void equipSaddle(CombinationMember member, ItemStack stack) {
		saddles.put(member, stack.copyWithCount(1)); sync();
	}
	/** A live menu view: the slot and direct interactions share the same equipped stack. */
	public Container saddleInventory(CombinationMember member) {
		return new ContainerSingleItem() {
			@Override public ItemStack getTheItem() { return saddles.getOrDefault(member, ItemStack.EMPTY); }
			@Override public void setTheItem(ItemStack stack) {
				boolean wasSaddled = saddles.containsKey(member);
				if (stack.isEmpty()) {
					saddles.remove(member);
					for (Entity rider : List.copyOf(entity.getPassengers())) {
						var seat = passengers.get(rider.getUUID());
						if (seat != null && seat.carrier().equals(member)) rider.stopRiding();
					}
				} else saddles.put(member, stack);
				sync();
				if (!wasSaddled && !stack.isEmpty() && entity.tickCount > 20)
					entity.playSound(net.minecraft.sounds.SoundEvents.HORSE_SADDLE, 0.5f, 1);
			}
			@Override public void setChanged() { setTheItem(getTheItem()); }
			@Override public int getMaxStackSize() { return 1; }
			@Override public boolean canPlaceItem(int slot, ItemStack stack) { return acceptsMount(member, stack, false); }
			@Override public boolean stillValid(Player player) {
				return entity.isAlive() && player.canInteractWithEntity(entity, 4.0) && canSaddle(member);
			}
		};
	}
	public int capacity() { receive(); return chests.keySet().stream().mapToInt(this::capacity).sum(); }
	public int capacity(@Nullable CombinationMember member) {
		var source = source(member);
		if (source == null) return 0;
		var rule = BionicGameplayRuntime.equipment(entity, BionicTrait.CARGO_CHEST, source.profile().entityTypeId());
		if (rule != null && rule.capacity() >= 0) return rule.capacity();
		String type = source.profile().entityTypeId().getPath();
		return type.equals("llama") || type.equals("trader_llama")
			? 3 * net.minecraft.util.Mth.clamp(source.profile().stableInt("Strength"), 1, 5) : 15;
	}
	@Nullable public SimpleContainer cargo(CombinationMember member) { receive(); return chests.get(member); }
	private SimpleContainer newCargo(CombinationMember member) {
		return new SimpleContainer(capacity(member)) {
			@Override public boolean stillValid(Player player) {
				return entity.isAlive() && player.canInteractWithEntity(entity, 4.0)
					&& chests.get(member) == this && entity.getBionicTraits().members(BionicTrait.CARGO_CHEST).contains(member);
			}
		};
	}
	public int seats() { receive(); return saddles.keySet().stream().mapToInt(this::seats).sum(); }
	private int seats(CombinationMember member) {
		var source = source(member);
		var rule = source == null ? null : BionicGameplayRuntime.equipment(entity, BionicTrait.RIDEABLE, source.profile().entityTypeId());
		return rule == null || rule.seats() < 0 ? isCamel(member) ? 2 : 1 : rule.seats();
	}
	private boolean isCamel(@Nullable CombinationMember member) {
		var source = source(member);
		return source != null && source.profile().entityTypeId().getPath().equals("camel");
	}
	public boolean camel() { return isCamel(saddleCarrier()); }
	public boolean jumpingDonor() {
		var source = source(saddleCarrier());
		return source != null && switch (source.profile().entityTypeId().getPath()) {
			case "horse", "donkey", "mule", "skeleton_horse", "zombie_horse", "camel" -> true;
			default -> false;
		};
	}
	@Nullable private SurgicalAssembly.Source source(@Nullable CombinationMember member) {
		var assembly = entity.getAssembly();
		return assembly == null || member == null || member.source() < 0 || member.source() >= assembly.sources().size()
			? null : assembly.sources().get(member.source());
	}
	@Nullable private CombinationMember defaultSaddleCarrier(ItemStack stack) {
		var assembly = entity.getAssembly();
		if (assembly == null) return null;
		var geometry = assembly.attackGeometry();
		var dominant = BionicTraitRuntime.dominant(entity, BionicTrait.RIDEABLE);
		return entity.getBionicTraits().members(BionicTrait.RIDEABLE).stream()
			.filter(member -> !saddles.containsKey(member) && acceptsMount(member, stack, false)).min(Comparator
			.comparing((CombinationMember member) -> geometry == null || !geometry.ridingSeats().containsKey(member))
			.thenComparing(member -> assembly.sources().get(member.source()) != dominant)
			.thenComparing(Comparator.comparingDouble((CombinationMember member) ->
				assembly.sources().get(member.source()).anatomy().volume(member.cube())).reversed())
			.thenComparing(ORDER)).orElse(null);
	}
	public boolean canSaddle(@Nullable CombinationMember member) {
		return member != null && entity.getBionicTraits().members(BionicTrait.RIDEABLE).contains(member);
	}
	/** The first passenger selects the active saddle and its riding behavior. */
	@Nullable public CombinationMember saddleCarrier() {
		receive();
		var first = entity.getFirstPassenger();
		var seat = first == null ? null : passengers.get(first.getUUID());
		return seat != null && saddles.containsKey(seat.carrier()) ? seat.carrier()
			: saddles.keySet().stream().min(ORDER).orElse(null);
	}
	@Nullable public PassengerSeat passengerSeat(Entity passenger) {
		if (DevouredPlayer.isInside(entity, passenger)) return null;
		receive();
		var assigned = passengers.get(passenger.getUUID());
		if (assigned != null && saddled(assigned.carrier()) && canSaddle(assigned.carrier())
			&& assigned.slot() >= 0 && assigned.slot() < seats(assigned.carrier()))
			return assigned;
		return freeSeat(passenger, null);
	}
	@Nullable private PassengerSeat freeSeat(Entity passenger, @Nullable CombinationMember selected) {
		if (selected != null) {
			int slot = saddles.containsKey(selected) && canSaddle(selected) ? firstFreeSlot(passenger, selected) : -1;
			return slot < 0 ? null : new PassengerSeat(selected, slot);
		}
		PassengerSeat result = null;
		for (var member : saddles.keySet()) {
			if (!canSaddle(member) || result != null && ORDER.compare(member, result.carrier()) >= 0) continue;
			int slot = firstFreeSlot(passenger, member);
			if (slot >= 0) result = new PassengerSeat(member, slot);
		}
		return result;
	}
	private int firstFreeSlot(Entity passenger, CombinationMember member) {
		for (int slot = 0; slot < seats(member); slot++) {
			boolean occupied = false;
			for (var entry : passengers.entrySet()) {
				var seat = entry.getValue();
				if (!entry.getKey().equals(passenger.getUUID()) && seat.carrier().equals(member) && seat.slot() == slot) {
					occupied = true;
					break;
				}
			}
			if (!occupied) return slot;
		}
		return -1;
	}
	public boolean canSeat(Entity passenger) { return passengerSeat(passenger) != null; }
	public void passengerAdded(Entity passenger) {
		if (entity.level().isClientSide) return;
		var seat = passengerSeat(passenger);
		if (seat != null) { passengers.put(passenger.getUUID(), seat); sync(); }
	}
	public void passengerRemoved(Entity passenger) {
		if (!entity.level().isClientSide && passengers.remove(passenger.getUUID()) != null) sync();
	}
	private void mount(Player player, CombinationMember member) {
		if (player.getVehicle() == entity) return;
		var seat = freeSeat(player, member);
		if (seat == null) return;
		passengers.put(player.getUUID(), seat);
		entity.setBionicSitting(false);
		if (!player.startRiding(entity)) passengers.remove(player.getUUID());
		sync();
	}
	public Vec3 seatAnchor(PassengerSeat assigned, SurgicalAssembly.RidingSeat seat) {
		var source = source(assigned.carrier());
		var rule = source == null ? null : BionicGameplayRuntime.equipment(entity, BionicTrait.RIDEABLE, source.profile().entityTypeId());
		if (rule != null && assigned.slot() >= 0 && assigned.slot() < rule.seatOffsets().size())
			return seat.first().add(seat.rotation().rotate(rule.seatOffsets().get(assigned.slot())));
		return assigned.slot() == 1 ? seat.second() : seat.first();
	}
	@Nullable public SurgicalAssembly.RidingSeat ridingSeat(CombinationMember carrier) {
		var assembly = entity.getAssembly();
		if (assembly == null || assembly.attackGeometry() == null) return null;
		var seat = assembly.attackGeometry().ridingSeats().get(carrier);
		return seat == null ? null : seat.rotation() != null ? seat
			: new SurgicalAssembly.RidingSeat(seat.first(), seat.second(), BionicRiding.restRotation(assembly, carrier));
	}
	public Vec3 carrierOrigin() {
		var assembly = entity.getAssembly();
		var carrier = saddleCarrier();
		return assembly == null || assembly.attackGeometry() == null || carrier == null ? Vec3.ZERO
			: assembly.attackGeometry().carrierOrigins().getOrDefault(carrier, Vec3.ZERO);
	}

	@Nullable private CombinationMember nearestSaddle(Player player, @Nullable Vec3 hit, SaddleAction action) {
		var candidates = action == SaddleAction.RIDE ? saddles.keySet() : entity.getBionicTraits().members(BionicTrait.RIDEABLE);
		return nearestCarrier(player, hit, candidates, member -> canSaddle(member) && switch (action) {
			case EQUIP -> !saddles.containsKey(member);
			case RIDE -> firstFreeSlot(player, member) >= 0;
			case INVENTORY -> true;
		});
	}
	/** Compare eligible equipment origins; a sole candidate needs no click transform or distance check. */
	@Nullable private CombinationMember nearestCarrier(Player player, @Nullable Vec3 hit,
		Set<CombinationMember> candidates, Predicate<CombinationMember> eligible) {
		CombinationMember selected = null;
		Vec3 point = null;
		double closest = Double.POSITIVE_INFINITY;
		var assembly = entity.getAssembly();
		var origins = assembly == null || assembly.attackGeometry() == null ? Map.<CombinationMember, Vec3>of()
			: assembly.attackGeometry().carrierOrigins();
		var pose = SkeletonPose.current(entity);
		for (var member : candidates) {
			if (!eligible.test(member)) continue;
			if (selected == null) {
				selected = member;
				continue;
			}
			if (point == null) {
				point = equipmentClickPoint(player, hit, pose != null);
				closest = carrierDistance(pose, origins, selected, point);
			}
			double distance = carrierDistance(pose, origins, member, point);
			if (distance < closest || distance == closest && ORDER.compare(member, selected) < 0) {
				closest = distance;
				selected = member;
			}
		}
		return selected;
	}
	private double carrierDistance(@Nullable SkeletonPose pose, Map<CombinationMember, Vec3> origins,
		CombinationMember member, Vec3 point) {
		Vec3 origin = origins.getOrDefault(member, Vec3.ZERO);
		return (pose == null ? origin : pose.carrier(entity, member).apply(origin)).distanceToSqr(point);
	}

	private Vec3 equipmentClickPoint(Player player, @Nullable Vec3 hit, boolean worldSpace) {
		Vec3 worldPoint;
		if (hit != null) {
			worldPoint = entity.position().add(hit);
		} else {
			Vec3 eye = player.getEyePosition();
			Vec3 end = eye.add(player.getLookAngle().scale(player.entityInteractionRange() + 1));
			worldPoint = entity.getBoundingBox().clip(eye, end).orElse(entity.position());
		}
		return worldSpace ? worldPoint : nativeClickPoint(worldPoint);
	}

	/** Pick the first retained cuboid along the same player ray used by entity interaction. */
	@Nullable private CombinationMember pick(Player player, @Nullable Vec3 hit) {
		var assembly = entity.getAssembly();
		if (assembly == null || assembly.attackGeometry() == null) return null;
		var geometry = assembly.attackGeometry();
		var pose = SkeletonPose.current(entity);
		Vec3 eye = player.getEyePosition();
		Vec3 tip = eye.add(player.getLookAngle().scale(player.entityInteractionRange() + 1));
		// Each rigid transform is an isometry: the fraction along the ray is comparable
		// across bones. The measured pose already includes any swimming or attachment tilt.
		var rays = pose == null ? null : new IdentityHashMap<SkeletonPose.Bone, PickRay>();
		var nativeRay = pose == null ? new PickRay(nativeClickPoint(eye), nativeClickPoint(tip)) : null;
		CombinationMember selected = null;
		double closest = Double.POSITIVE_INFINITY;
		for (var entry : geometry.carrierCubes().entrySet()) {
			var ray = pose == null ? nativeRay : rays.computeIfAbsent(pose.carrier(entity, entry.getKey()),
				bone -> new PickRay(bone.inverse(eye), bone.inverse(tip)));
			List<Vec3> corners = entry.getValue();
			Vec3 base = corners.getFirst();
			Vec3 a = corners.get(1).subtract(base), b = corners.get(2).subtract(base), c = corners.get(4).subtract(base);
			Vec3 localStart = project(ray.start.subtract(base), a, b, c), localEnd = project(ray.end.subtract(base), a, b, c);
			var intersection = new AABB(0, 0, 0, 1, 1, 1).inflate(0.04).clip(localStart, localEnd);
			if (intersection.isEmpty()) continue;
			double distance = localStart.distanceToSqr(intersection.get()) / Math.max(1.0e-9, localStart.distanceToSqr(localEnd));
			if (distance < closest || distance == closest && (selected == null || ORDER.compare(entry.getKey(), selected) < 0)) {
				closest = distance; selected = entry.getKey();
			}
		}
		for (var entry : geometry.equipmentBounds().entrySet()) {
			var member = entry.getKey(); var bounds = entry.getValue();
			for (var visual : activeBounds(member, bounds)) {
				var ray = pose == null ? nativeRay : rays.computeIfAbsent(pose.carrier(entity, member),
					bone -> new PickRay(bone.inverse(eye), bone.inverse(tip)));
				var intersection = box(visual).clip(ray.start, ray.end);
				if (intersection.isEmpty()) continue;
				double distance = ray.start.distanceToSqr(intersection.get()) / Math.max(1.0e-9, ray.start.distanceToSqr(ray.end));
				if (distance < closest || distance == closest && (selected == null || ORDER.compare(member, selected) < 0)) {
					closest = distance; selected = member;
				}
			}
		}
		if (!geometry.carrierCubes().isEmpty()) return selected;
		// Assemblies saved before cuboid picking retain their per-cube attachment origins.
		Vec3 point = nativeClickPoint(hit == null ? tip : entity.position().add(hit));
		return geometry.carrierOrigins().entrySet().stream().min(Comparator
			.comparingDouble((Map.Entry<CombinationMember, Vec3> entry) -> entry.getValue().distanceToSqr(point))
			.thenComparing(Map.Entry::getKey, ORDER)).map(Map.Entry::getKey).orElse(null);
	}
	private record PickRay(Vec3 start, Vec3 end) {}

	private Vec3 nativeClickPoint(Vec3 world) {
		Vec3 point = entity.worldToBody(world);
		if (entity.isBlockAttached()) return point;
		Vec3 pivot = carrierOrigin();
		return pivot.add(BionicRiding.inverse(BionicRiding.bodyRotation(entity, 1)).rotate(point.subtract(pivot)));
	}

	private List<SurgicalAssembly.VisualBounds> activeBounds(CombinationMember member,
		SurgicalAssembly.CarrierEquipmentBounds bounds) {
		List<SurgicalAssembly.VisualBounds> active = new ArrayList<>(2);
		if (saddled(member) && bounds.saddle() != null) active.add(bounds.saddle());
		if (hasChest(member) && bounds.chest() != null) active.add(bounds.chest());
		return active;
	}
	private static AABB box(SurgicalAssembly.VisualBounds bounds) {
		return new AABB(bounds.minX(), bounds.minY(), bounds.minZ(), bounds.maxX(), bounds.maxY(), bounds.maxZ());
	}
	/** One pick-only multipart envelope admits clicks on native tack outside the body's collision. */
	@Nullable public AABB interactionBounds() {
		var assembly = entity.getAssembly();
		if (assembly == null || assembly.attackGeometry() == null) return null;
		var pose = SkeletonPose.current(entity);
		AABB result = null;
		for (var entry : assembly.attackGeometry().equipmentBounds().entrySet()) {
			for (var bounds : activeBounds(entry.getKey(), entry.getValue())) {
				if (pose != null) {
					var bone = pose.carrier(entity, entry.getKey());
					AABB measured = BionicRiding.rotateBounds(box(bounds), Vec3.ZERO, bone.rotation()).move(bone.translation());
					result = result == null ? measured : result.minmax(measured);
					continue;
				}
				AABB transformed = entity.isBlockAttached()
					? BionicRiding.rotateBounds(box(bounds), Vec3.ZERO, entity.blockAttachmentRotation())
					: BionicRiding.rotateBounds(box(bounds), carrierOrigin(), BionicRiding.bodyRotation(entity, 1));
				transformed = BionicRiding.rotateBounds(transformed, Vec3.ZERO,
					com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation.around(new Vec3(0, 1, 0), entity.isBlockAttached() ? 0 : -entity.yBodyRot))
					.move(entity.position());
				result = result == null ? transformed : result.minmax(transformed);
			}
		}
		return result;
	}

	private static Vec3 project(Vec3 point, Vec3 a, Vec3 b, Vec3 c) {
		return new Vec3(point.dot(a) / Math.max(a.lengthSqr(), 1.0e-9),
			point.dot(b) / Math.max(b.lengthSqr(), 1.0e-9), point.dot(c) / Math.max(c.lengthSqr(), 1.0e-9));
	}

	public Set<SurgicalAssembly.CombinationMember> armMembers(InteractionHand hand) {
		var assembly = entity.getAssembly();
		var arm = mainHandArm();
		if (hand != InteractionHand.MAIN_HAND || arm == null) return Set.of();
		var limb = assembly.primaryLimbOf(arm.sourceId(), arm.cubeId());
		if (limb == null) return Set.of();
		Set<SurgicalAssembly.CombinationMember> members = new java.util.HashSet<>();
		for (int source = 0; source < assembly.sources().size(); source++) {
			var present = assembly.sources().get(source).presentCubes();
			for (int cube = present.nextSetBit(0); cube >= 0; cube = present.nextSetBit(cube + 1))
				if (limb.equals(assembly.primaryLimbOf(source, cube)))
					members.add(new SurgicalAssembly.CombinationMember(source, cube));
		}
		return Set.copyOf(members);
	}
	/** Weapon use belongs to this arm's own active carrier tissue, including its forearm. */
	public boolean canUseWeapon(SurgicalAssembly.ArmAttackGeometry arm) {
		var assembly = entity.getAssembly();
		if (assembly == null || arm.sourceId() < 0 || entity.isBionicWing(arm)) return false;
		var limb = assembly.primaryLimbOf(arm.sourceId(), arm.cubeId());
		return limb != null && entity.getBionicTraits().members(BionicTrait.LOOT_PICKUP).stream()
			.anyMatch(member -> limb.equals(assembly.primaryLimbOf(member.source(), member.cube())));
	}
	/** One arm with weapon-use tissue owns the main-hand slot, regardless of the body's number of arms. */
	@Nullable public SurgicalAssembly.ArmAttackGeometry mainHandArm() {
		var assembly = entity.getAssembly();
		if (assembly == null || assembly.attackGeometry() == null) return null;
		var arms = entity.getMainArm() == HumanoidArm.LEFT ? assembly.attackGeometry().left() : assembly.attackGeometry().right();
		for (var arm : arms)
			if (canUseWeapon(arm)) return arm;
		return null;
	}
	/** Bind to the last cube of the distal rigid segment, selected once from the baked rest geometry. */
	@Nullable public CombinationMember mainHandCarrier() {
		var arm = mainHandArm();
		if (arm == null) return null;
		var assembly = entity.getAssembly();
		var shoulder = assembly.primaryLimbOf(arm.sourceId(), arm.cubeId());
		var distal = shoulder;
		if (shoulder != null)
			for (var limb : assembly.effectiveLimbs())
				if (limb.type() == SurgicalLimbType.ELBOW
					&& shoulder.equals(assembly.primaryLimbOf(limb.parentSource(), limb.parentCube()))) {
					distal = limb;
					break;
				}
		if (distal == null) return null;
		var anchor = new CombinationMember(distal.childSource(), distal.childCube());
		if (weaponCarrierAssembly != assembly || !anchor.equals(weaponCarrierAnchor)) {
			weaponCarrier = terminalCarrier(assembly, distal);
			weaponCarrierAssembly = assembly;
			weaponCarrierAnchor = anchor;
		}
		return weaponCarrier;
	}
	private static CombinationMember terminalCarrier(SurgicalAssembly assembly, SurgicalAssembly.Limb distal) {
		var anchor = new CombinationMember(distal.childSource(), distal.childCube());
		var geometry = assembly.attackGeometry();
		Vec3 parent = geometry.carrierOrigins().get(new CombinationMember(distal.parentSource(), distal.parentCube()));
		if (parent == null) return anchor;
		var members = assembly.rotatingGroup(anchor.source(), anchor.cube());
		Vec3 center = Vec3.ZERO;
		int count = 0;
		for (var member : members) {
			Vec3 origin = geometry.carrierOrigins().get(member);
			if (origin != null) { center = center.add(origin); count++; }
		}
		if (count == 0) return anchor;
		Vec3 direction = center.scale(1.0d / count).subtract(parent);
		if (direction.lengthSqr() < 1.0e-8d) return anchor;
		direction = direction.normalize();
		CombinationMember terminal = anchor;
		double furthest = Double.NEGATIVE_INFINITY;
		for (var member : members) {
			var corners = geometry.carrierCubes().get(member);
			if (corners == null) continue;
			double projection = Double.NEGATIVE_INFINITY;
			for (Vec3 corner : corners)
				projection = Math.max(projection, corner.subtract(parent).dot(direction));
			if (projection > furthest + 1.0e-8d
				|| Math.abs(projection - furthest) <= 1.0e-8d && ORDER.compare(member, terminal) < 0) {
				terminal = member;
				furthest = projection;
			}
		}
		return terminal;
	}
	public boolean accepts(InteractionHand hand, ItemStack stack) {
		Set<SurgicalAssembly.CombinationMember> members = armMembers(hand);
		if (members.isEmpty()) return false;
		return SlimeBionicEntity.isAttackWeapon(stack);
	}

	/** Axe removal takes precedence over opening the mount inventory, including for loaded boxes. */
	public InteractionResult removeChest(Player player, InteractionHand hand, @Nullable Vec3 hit) {
		if (!player.isShiftKeyDown() || !(player.getItemInHand(hand).getItem() instanceof AxeItem) || !mayUse(player))
			return InteractionResult.PASS;
		receive();
		if (chests.isEmpty()) return InteractionResult.PASS;
		var member = pick(player, hit);
		if (!chests.containsKey(member)) return InteractionResult.PASS;
		var removal = BionicGameplayRuntime.post(BionicGameplayRuntime.event(BionicGameplayEvent.Kind.EQUIPMENT, entity,
			com.nobodiiiii.createbiotech.CreateBiotech.asResource("remove_chest")).interaction(player, hand, player.getItemInHand(hand)));
		if (removal.isCancelled()) return InteractionResult.FAIL;
		if (!entity.level().isClientSide) {
			dropChest(chests.remove(member));
			sync(); BionicGameplayRuntime.post(removal.after());
		}
		return InteractionResult.sidedSuccess(entity.level().isClientSide);
	}
	private boolean acceptsMount(CombinationMember member, ItemStack item, boolean chest) {
		var source = source(member); if (source == null) return false;
		var rule = BionicGameplayRuntime.equipment(entity, chest ? BionicTrait.CARGO_CHEST : BionicTrait.RIDEABLE, source.profile().entityTypeId());
		var selector = rule == null ? null : chest ? rule.chestItem() : rule.saddleItem();
		return selector == null ? item.is(chest ? Items.CHEST : Items.SADDLE) : selector.item(item);
	}
	private InteractionResult equipmentAction(Player player, InteractionHand hand, Runnable action) {
		var event = BionicGameplayRuntime.post(BionicGameplayRuntime.event(BionicGameplayEvent.Kind.EQUIPMENT, entity,
			com.nobodiiiii.createbiotech.CreateBiotech.asResource("equipment")).interaction(player, hand, player.getItemInHand(hand)));
		if (event.isCancelled()) return InteractionResult.FAIL;
		if (!entity.level().isClientSide) action.run();
		var result = InteractionResult.sidedSuccess(entity.level().isClientSide);
		event.setResult(result); BionicGameplayRuntime.post(event.after());
		return result;
	}
	public InteractionResult interact(Player player, InteractionHand hand, @Nullable Vec3 hit) {
		if (entity.getBionicOwnerId() != null && !mayUse(player)) return InteractionResult.PASS;
		receive();
		ItemStack held = player.getItemInHand(hand);
		var member = player.isShiftKeyDown() ? pick(player, hit) : null;
		if (player.isShiftKeyDown()) {
			if (held.is(Items.SHEARS) && saddled(member)) {
				return equipmentAction(player, hand, () -> {
					for (Entity rider : List.copyOf(entity.getPassengers())) {
						var seat = passengers.get(rider.getUUID());
						if (seat != null && seat.carrier().equals(member)) rider.stopRiding();
					}
					give(player, saddles.remove(member)); sync();
				});
			} else if (!mayUse(player)) {
				return InteractionResult.PASS;
			} else if (accepts(InteractionHand.MAIN_HAND, held)) {
				return equipmentAction(player, hand, () -> {
					normalizeWeaponHands();
					ItemStack previous = entity.getMainHandItem();
					entity.equipBionicLoot(EquipmentSlot.MAINHAND, held.copyWithCount(1));
					held.consume(1, player); give(player, previous);
				});
			} else if (held.isEmpty() && hasChest(member) && mayOpenInventory(player)) {
				return equipmentAction(player, hand, () -> openCarrierInventory(player, member));
			} else if (held.isEmpty() && !entity.getMainHandItem().isEmpty()) {
				return equipmentAction(player, hand, () -> { give(player, entity.getMainHandItem()); entity.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY); });
			} else return InteractionResult.PASS;
		}
		if (mayUse(player) && entity.getBionicTraits().members(BionicTrait.CARGO_CHEST).stream().anyMatch(m -> acceptsMount(m, held, true))) {
			var chest = nearestCarrier(player, hit, entity.getBionicTraits().members(BionicTrait.CARGO_CHEST),
				candidate -> !chests.containsKey(candidate) && acceptsMount(candidate, held, true));
			if (chest != null) {
				return equipmentAction(player, hand, () -> {
					var cargo = newCargo(chest); chests.put(chest, cargo); chestItems.put(cargo, held.copyWithCount(1)); held.consume(1, player);
					boolean llama = source(chest).profile().entityTypeId().getPath().endsWith("llama");
					entity.playSound(llama ? net.minecraft.sounds.SoundEvents.LLAMA_CHEST : net.minecraft.sounds.SoundEvents.DONKEY_CHEST,
						1, (entity.getRandom().nextFloat() - entity.getRandom().nextFloat()) * 0.2f + 1); sync();
				});
			}
		}
		if (entity.hasRideableCarrier() && acceptsSaddle(held)) {
			var saddle = nearestCarrier(player, hit, entity.getBionicTraits().members(BionicTrait.RIDEABLE), m -> canSaddle(m) && !saddles.containsKey(m) && acceptsMount(m, held, false));
			if (saddle != null && acceptsMount(saddle, held, false)) {
				return equipmentAction(player, hand, () -> {
					equipSaddle(saddle, held); held.consume(1, player);
					entity.playSound(net.minecraft.sounds.SoundEvents.HORSE_SADDLE, 0.5f, 1);
				});
			}
		}
		return InteractionResult.PASS;
	}
	/** Both vanilla's OPEN_INVENTORY command and secondary interaction use this entry point. */
	public boolean openInventory(Player player, @Nullable Vec3 hit) {
		if (!entity.hasRideableCarrier() || !mayOpenInventory(player)) return false;
		receive();
		var seat = entity.hasPassenger(player) ? passengerSeat(player) : null;
		var member = seat == null ? nearestSaddle(player, hit, SaddleAction.INVENTORY) : seat.carrier();
		if (member == null) return false;
		openCarrierInventory(player, member);
		return true;
	}
	private void openCarrierInventory(Player player, CombinationMember member) {
		if (entity.level().isClientSide) return;
		InventoryView view = new InventoryView();
		int page = Math.max(0, view.saddleMembers().indexOf(member)) / BionicCargoMenu.SADDLES_PER_PAGE;
		player.openMenu(new SimpleMenuProvider((id, inventory, opener) ->
			new BionicCargoMenu(id, inventory, entity, view, page), entity.getDisplayName()),
			buffer -> { buffer.writeInt(entity.getId()); buffer.writeVarInt(view.saddleMembers().size());
				buffer.writeVarInt(view.cargo().getContainerSize()); buffer.writeVarInt(page); });
	}
	/** AbstractHorse/Camel: let the held item interact before falling through to mounting. */
	public InteractionResult ride(Player player, InteractionHand hand, @Nullable Vec3 hit) {
		if (player.isSecondaryUseActive()) return InteractionResult.PASS;
		receive();
		if (!entity.hasRideableCarrier()) return InteractionResult.PASS;
		var member = nearestSaddle(player, hit, SaddleAction.RIDE);
		if (member == null) return InteractionResult.PASS;
		ItemStack held = player.getItemInHand(hand);
		if (!held.isEmpty()) {
			InteractionResult result = held.interactLivingEntity(player, entity, hand);
			if (result.consumesAction()) return result;
		}
		if (!entity.level().isClientSide) mount(player, member);
		return InteractionResult.sidedSuccess(entity.level().isClientSide);
	}

	private static void give(Player player, ItemStack stack) {
		if (!stack.isEmpty() && !player.getInventory().add(stack)) player.drop(stack, false);
	}
	public void tick() {
		if (entity.level().isClientSide) return;
		normalizeWeaponHands();
		// Nothing equipped and nobody mounted: every loop below would be a no-op.
		if (saddles.isEmpty() && chests.isEmpty() && passengers.isEmpty() && entity.getPassengers().isEmpty())
			return;
		boolean changed = false;
		for (var entry : List.copyOf(chests.entrySet())) {
			int capacity = capacity(entry.getKey()); var old = entry.getValue();
			if (old.getContainerSize() == capacity) continue;
			var resized = newCargo(entry.getKey());
			for (int i = 0; i < old.getContainerSize(); i++) {
				var stack = old.removeItemNoUpdate(i);
				if (i < capacity) resized.setItem(i, stack); else entity.spawnAtLocation(stack);
			}
			chestItems.put(resized, chestItems.getOrDefault(old, new ItemStack(Items.CHEST))); chestItems.remove(old);
			chests.put(entry.getKey(), resized); changed = true;
		}
		for (Entity rider : List.copyOf(entity.getPassengers())) {
			var seat = passengers.get(rider.getUUID());
			if (seat != null && seat.slot() >= seats(seat.carrier())) { rider.stopRiding(); changed = true; }
		}
		for (var member : Set.copyOf(saddles.keySet())) {
			if (canSaddle(member)) continue;
			for (Entity rider : List.copyOf(entity.getPassengers())) {
				var seat = passengers.get(rider.getUUID());
				if (seat != null && seat.carrier().equals(member)) rider.stopRiding();
			}
			entity.spawnAtLocation(saddles.remove(member)); changed = true;
		}
		for (var member : Set.copyOf(chests.keySet())) {
			if (entity.getBionicTraits().members(BionicTrait.CARGO_CHEST).contains(member)) continue;
			dropChest(chests.remove(member)); changed = true;
		}
		Set<UUID> riders = entity.getPassengers().stream().map(Entity::getUUID).collect(java.util.stream.Collectors.toSet());
		changed |= passengers.keySet().removeIf(id -> !riders.contains(id));
		for (Entity rider : entity.getPassengers()) if (!passengers.containsKey(rider.getUUID())) passengerAdded(rider);
		if (changed) sync();
	}
	/** Mob.aiStep and pickUpItem own discovery, pickup events and removal. */
	public ItemStack equipLoot(ItemStack incoming) {
		if (!entity.getBionicTraits().has(BionicTrait.LOOT_PICKUP)) return ItemStack.EMPTY;
		normalizeWeaponHands();
		if (!accepts(InteractionHand.MAIN_HAND, incoming)
			|| !entity.canReplaceBionicWeapon(incoming, entity.getMainHandItem())) return ItemStack.EMPTY;
		entity.spawnAtLocation(entity.getMainHandItem());
		ItemStack equipped = incoming.copyWithCount(1);
		entity.equipBionicLoot(EquipmentSlot.MAINHAND, equipped);
		return equipped;
	}
	/** Keep weapons on an eligible arm, dropping invalid or excess equipment without deleting it. */
	private void normalizeWeaponHands() {
		if (entity.level().isClientSide || !entity.isAlive()) return;
		ItemStack offhand = entity.getOffhandItem();
		if (!offhand.isEmpty()) {
			entity.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			if (entity.getMainHandItem().isEmpty() && accepts(InteractionHand.MAIN_HAND, offhand)) {
				entity.equipBionicLoot(EquipmentSlot.MAINHAND, offhand.copyWithCount(1));
				offhand.shrink(1);
			}
			if (!offhand.isEmpty()) entity.spawnAtLocation(offhand);
		}
		ItemStack mainhand = entity.getMainHandItem();
		if (!mainhand.isEmpty() && !accepts(InteractionHand.MAIN_HAND, mainhand)) {
			entity.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			entity.spawnAtLocation(mainhand);
			return;
		}
		if (mainhand.getCount() > 1) {
			ItemStack surplus = mainhand.copyWithCount(mainhand.getCount() - 1);
			entity.setItemSlot(EquipmentSlot.MAINHAND, mainhand.copyWithCount(1));
			entity.spawnAtLocation(surplus);
		}
	}
	private void dropChest(SimpleContainer cargo) {
		entity.spawnAtLocation(chestItems.getOrDefault(cargo, new ItemStack(Items.CHEST)));
		chestItems.remove(cargo);
		for (int slot = 0; slot < cargo.getContainerSize(); slot++) entity.spawnAtLocation(cargo.removeItemNoUpdate(slot));
	}
	/** Copies the mounted items and cargo for the carried-item snapshot. */
	public List<ItemStack> copyMountEquipment() {
		List<ItemStack> items = new ArrayList<>();
		saddles.values().forEach(stack -> items.add(stack.copy()));
		for (SimpleContainer cargo : chests.values()) {
			items.add(chestItems.getOrDefault(cargo, new ItemStack(Items.CHEST)).copy());
			for (int slot = 0; slot < cargo.getContainerSize(); slot++) {
				ItemStack stack = cargo.getItem(slot);
				if (!stack.isEmpty()) items.add(stack.copy());
			}
		}
		return items;
	}
	/** Transfer mount equipment and every cargo stack when unpacking onto a surgical table. */
	public List<ItemStack> removeMountEquipment() {
		if (saddles.isEmpty() && chests.isEmpty()) return List.of();
		entity.ejectPassengers();
		List<ItemStack> removed = new ArrayList<>(saddles.values());
		for (SimpleContainer cargo : chests.values()) {
			removed.add(chestItems.getOrDefault(cargo, new ItemStack(Items.CHEST)).copy());
			for (int slot = 0; slot < cargo.getContainerSize(); slot++) {
				ItemStack stack = cargo.removeItemNoUpdate(slot);
				if (!stack.isEmpty()) removed.add(stack);
			}
		}
		clearMountEquipment();
		return removed;
	}

	public void clearMountEquipmentAfterDeath() {
		chests.values().forEach(SimpleContainer::clearContent);
		clearMountEquipment();
	}

	private void clearMountEquipment() {
		saddles.clear();
		chests.clear();
		chestItems.clear();
		passengers.clear();
		sync();
	}
	private static CompoundTag memberTag(CombinationMember member) {
		CompoundTag tag = new CompoundTag(); tag.putInt("Source", member.source()); tag.putInt("Cube", member.cube()); return tag;
	}
	private static CombinationMember member(CompoundTag tag) { return new CombinationMember(tag.getInt("Source"), tag.getInt("Cube")); }
	private ListTag savePassengers() {
		ListTag list = new ListTag();
		passengers.forEach((id, seat) -> {
			CompoundTag tag = memberTag(seat.carrier()); tag.putUUID("Passenger", id); tag.putInt("Seat", seat.slot()); list.add(tag);
		});
		return list;
	}
	private void loadPassengers(CompoundTag tag) {
		passengers.clear(); ListTag list = tag.getList("Passengers", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag entry = list.getCompound(i);
			if (entry.hasUUID("Passenger")) passengers.put(entry.getUUID("Passenger"), new PassengerSeat(member(entry), entry.getInt("Seat")));
		}
	}
	private void sync() {
		CompoundTag snapshot = new CompoundTag(); ListTag list = new ListTag();
		Set<CombinationMember> members = new TreeSet<>(ORDER); members.addAll(saddles.keySet()); members.addAll(chests.keySet());
		for (var member : members) {
			CompoundTag entry = memberTag(member); entry.putBoolean("Saddle", saddles.containsKey(member));
			entry.putBoolean("Chest", chests.containsKey(member)); list.add(entry);
		}
		snapshot.put("Cubes", list); snapshot.put("Passengers", savePassengers()); entity.setBionicEquipmentData(snapshot);
	}
	private void receive() {
		if (!entity.level().isClientSide) return;
		CompoundTag snapshot = entity.getBionicEquipmentData();
		if (snapshot == lastSnapshot) return;
		lastSnapshot = snapshot; saddles.clear(); chests.clear(); chestItems.clear();
		ListTag list = snapshot.getList("Cubes", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag entry = list.getCompound(i); var member = member(entry);
			if (entry.getBoolean("Saddle")) saddles.put(member, new ItemStack(Items.SADDLE));
			if (entry.getBoolean("Chest")) chests.put(member, newCargo(member));
		}
		loadPassengers(snapshot);
	}
	public void save(CompoundTag root) {
		CompoundTag tag = new CompoundTag(); ListTag list = new ListTag();
		Set<CombinationMember> members = new TreeSet<>(ORDER); members.addAll(saddles.keySet()); members.addAll(chests.keySet());
		for (var member : members) {
			CompoundTag entry = memberTag(member);
			if (saddles.containsKey(member)) entry.put("Saddle", saddles.get(member).save(entity.registryAccess()));
			SimpleContainer cargo = chests.get(member);
			if (cargo != null) {
				entry.putBoolean("Chest", true); entry.put("ChestItem", chestItems.getOrDefault(cargo, new ItemStack(Items.CHEST)).save(entity.registryAccess())); entry.putInt("Capacity", cargo.getContainerSize()); ListTag items = new ListTag();
				for (int slot = 0; slot < cargo.getContainerSize(); slot++) if (!cargo.getItem(slot).isEmpty()) {
					CompoundTag item = new CompoundTag(); item.putInt("Slot", slot);
					item.put("Item", cargo.getItem(slot).save(entity.registryAccess())); items.add(item);
				}
				entry.put("Items", items);
			}
			list.add(entry);
		}
		tag.put("Cubes", list); tag.put("Passengers", savePassengers()); root.put("BionicEquipment", tag);
	}
	private void loadItems(SimpleContainer cargo, CompoundTag tag) {
		ListTag items = tag.getList("Items", Tag.TAG_COMPOUND);
		for (int i = 0; i < items.size(); i++) {
			CompoundTag item = items.getCompound(i); int slot = item.getInt("Slot");
			if (slot >= 0 && slot < cargo.getContainerSize())
				cargo.setItem(slot, ItemStack.parseOptional(entity.registryAccess(), item.getCompound("Item")));
		}
	}
	public void load(CompoundTag root) {
		CompoundTag tag = root.getCompound("BionicEquipment"); saddles.clear(); chests.clear(); chestItems.clear();
		ListTag list = tag.getList("Cubes", Tag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) {
			CompoundTag entry = list.getCompound(i); var member = member(entry);
			ItemStack saddle = ItemStack.parseOptional(entity.registryAccess(), entry.getCompound("Saddle"));
			if (!saddle.isEmpty()) saddles.put(member, saddle.copyWithCount(1));
			if (entry.getBoolean("Chest")) { SimpleContainer cargo = new SimpleContainer(Math.clamp(entry.contains("Capacity") ? entry.getInt("Capacity") : capacity(member), 0, 54)); loadItems(cargo, entry); chests.put(member, cargo);
				ItemStack chestItem = ItemStack.parseOptional(entity.registryAccess(), entry.getCompound("ChestItem"));
				chestItems.put(cargo, chestItem.isEmpty() ? new ItemStack(Items.CHEST) : chestItem.copyWithCount(1)); }
		}
		loadPassengers(tag); sync();
	}
}
