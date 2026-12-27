package com.nobodiiiii.createbiotech.content.slimemimic;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.authlib.GameProfile;
import com.nobodiiiii.createbiotech.content.petridish.PetriDishBlock;
import com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock;
import com.nobodiiiii.createbiotech.entity.PlayerMimicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.item.CBItemData;
import com.nobodiiiii.createbiotech.registry.CBEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/** A reusable biological template, or a full snapshot of an existing mimic or bionic body. */
public class GreenprintItem extends Item {

	private static final String ENTITY_DATA = "MimicEntity";

	public GreenprintItem(Properties properties) {
		super(properties);
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		return recordedEntity(stack) != null;
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
		InteractionHand hand) {
		if (player.isSpectator())
			return InteractionResult.PASS;
		if (player.isShiftKeyDown())
			return clearBinding(stack, player);
		if (!canRecord(target))
			return InteractionResult.PASS;
		// A bound greenprint keeps its snapshot until the player explicitly clears it.
		if (recordedEntity(stack) != null)
			return InteractionResult.sidedSuccess(player.level().isClientSide);
		if (player.level().isClientSide)
			return InteractionResult.SUCCESS;

		CompoundTag entityData = snapshot(target);
		if (entityData == null)
			return InteractionResult.FAIL;
		CBItemData.edit(stack, data -> data.put(ENTITY_DATA, entityData));
		player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.recorded",
			target.getDisplayName()), true);
		return InteractionResult.CONSUME;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		return player.isShiftKeyDown()
			? new InteractionResultHolder<>(clearBinding(stack, player), stack)
			: InteractionResultHolder.pass(stack);
	}

	@Override
	public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
		Player player = context.getPlayer();
		if (blocksDirectRelease(context))
			return InteractionResult.PASS;
		// Clear before chests and other interactive blocks can consume the click.
		return player != null && player.isShiftKeyDown()
			? clearBinding(stack, player) : InteractionResult.PASS;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		ItemStack stack = context.getItemInHand();
		Player player = context.getPlayer();
		// Only the chamber accepts a greenprint. Don't release a copy on top of a dish.
		if (blocksDirectRelease(context)) {
			if (player != null && !context.getLevel().isClientSide && isBound(stack)
				&& context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof PetriDishBlock)
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.cultivate"), true);
			return InteractionResult.FAIL;
		}
		if (player != null && player.isShiftKeyDown())
			return clearBinding(stack, player);
		CompoundTag recorded = recordedEntity(stack);
		if (recorded == null)
			return InteractionResult.PASS;

		Level level = context.getLevel();
		if (isOrdinary(recorded)) {
			if (player != null && !level.isClientSide)
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.cultivate"), true);
			return InteractionResult.sidedSuccess(level.isClientSide);
		}
		BlockPos clickedPos = context.getClickedPos();
		BlockPos spawnPos = level.getBlockState(clickedPos).getCollisionShape(level, clickedPos).isEmpty()
			? clickedPos : clickedPos.relative(context.getClickedFace());
		if (player != null && (player.isSpectator() || !level.mayInteract(player, clickedPos)
			|| !player.mayUseItemAt(spawnPos, context.getClickedFace(), stack)))
			return InteractionResult.FAIL;
		if (!(level instanceof ServerLevel serverLevel))
			return InteractionResult.SUCCESS;

		CompoundTag entityData = recorded.copy();
		prepareCopy(entityData);
		// Loading the saved entity avoids spawn finalization rerolling its variants or equipment.
		Entity copy = EntityType.loadEntityRecursive(entityData, serverLevel, entity -> entity);
		if (!(copy instanceof LivingEntity living) || !canReleaseDirectly(living))
			return failedPlacement(player);
		// Some entity loaders resize their body after loading health; restore it after the full load.
		if (entityData.contains("Health", Tag.TAG_ANY_NUMERIC))
			living.setHealth(entityData.getFloat("Health"));
		living.moveTo(spawnPos.getX() + 0.5, spawnPos.getY(), spawnPos.getZ() + 0.5,
			living.getYRot(), living.getXRot());
		if (!living.isAlive() || level.isOutsideBuildHeight(spawnPos)
			|| living.getBoundingBox().maxY > level.getMaxBuildHeight()
			|| !level.getWorldBorder().isWithinBounds(living.getBoundingBox())
			|| !level.noCollision(living) || !serverLevel.addFreshEntity(living))
			return failedPlacement(player);

		level.gameEvent(player, GameEvent.ENTITY_PLACE, living.position());
		if (player != null)
			player.awardStat(Stats.ITEM_USED.get(this));
		return InteractionResult.CONSUME;
	}

	private static boolean blocksDirectRelease(UseOnContext context) {
		var block = context.getLevel().getBlockState(context.getClickedPos()).getBlock();
		return block instanceof SlimeCultureChamberBlock || block instanceof PetriDishBlock;
	}

	InteractionResult clearBinding(ItemStack stack, Player player) {
		if (player.isSpectator())
			return InteractionResult.PASS;
		if (!player.level().isClientSide && recordedEntity(stack) != null) {
			CBItemData.edit(stack, data -> data.remove(ENTITY_DATA));
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.cleared"), true);
		}
		return InteractionResult.sidedSuccess(player.level().isClientSide);
	}

	@Nullable
	private static CompoundTag recordedEntity(ItemStack stack) {
		if (!stack.is(CBItems.GREENPRINT.get()))
			return null;
		CompoundTag data = CBItemData.getReadOnly(stack);
		return data != null && data.contains(ENTITY_DATA, Tag.TAG_COMPOUND) ? data.getCompound(ENTITY_DATA) : null;
	}

	static boolean isBlank(ItemStack stack) {
		return stack.is(CBItems.GREENPRINT.get()) && recordedEntity(stack) == null;
	}

	public static boolean isBound(ItemStack stack) {
		return recordedEntity(stack) != null;
	}

	private static boolean isOrdinary(CompoundTag recorded) {
		return !recorded.getBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG)
			&& !recorded.contains("SurgicalAssembly", Tag.TAG_COMPOUND);
	}

	/** The chamber checks the server's mimic list for new specimens. */
	public static boolean canCultivate(ItemStack stack) {
		return cultivableEntity(stack) != null;
	}

	@Nullable
	private static CompoundTag cultivableEntity(ItemStack stack) {
		CompoundTag recorded = recordedEntity(stack);
		if (recorded == null || !isOrdinary(recorded))
			return recorded;
		EntityType<?> type = EntityType.byString(recorded.getString("id")).orElse(null);
		return type != null && SlimeMimicHandler.canBecomeSlimeMimic(type) ? recorded : null;
	}

	/** A new mimic, even when the recorded bionic body had been restored to its source form. */
	@Nullable
	public static CompoundTag cultivationEntity(ItemStack stack) {
		CompoundTag recorded = cultivableEntity(stack);
		if (recorded == null)
			return null;
		CompoundTag entity = SlimeMimicHandler.createPreparedEntityTag(recorded);
		prepareCopy(entity);
		// Loading an unspawned entity with a team would register a phantom scoreboard member.
		entity.remove("Team");
		entity.getCompound("NeoForgeData").remove(SlimeMimicHandler.HAUNTED_MIMIC_TAG);
		if (entity.contains("SurgicalAssembly", Tag.TAG_COMPOUND))
			entity.putBoolean("BionicSourceForm", false);
		return entity;
	}

	/** Return a detached display copy. Never change the stored mimic or its assembly. */
	@Nullable
	public static CompoundTag previewEntity(CompoundTag binding) {
		if (!binding.contains(ENTITY_DATA, Tag.TAG_COMPOUND))
			return null;
		CompoundTag entity = binding.getCompound(ENTITY_DATA).copy();
		prepareCopy(entity);
		entity.remove("Team");
		entity.putBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG, false);
		if (entity.contains("SurgicalAssembly", Tag.TAG_COMPOUND))
			entity.putBoolean("BionicSourceForm", true);
		return entity;
	}

	@Nullable
	static CompoundTag exportBinding(ItemStack stack) {
		CompoundTag entity = recordedEntity(stack);
		if (entity == null)
			return null;
		CompoundTag file = new CompoundTag();
		file.put(ENTITY_DATA, entity.copy());
		return file;
	}

	@Nullable
	static ItemStack importBinding(ItemStack blank, CompoundTag file, ServerLevel level) {
		if (!isBlank(blank) || !file.contains(ENTITY_DATA, Tag.TAG_COMPOUND))
			return null;
		CompoundTag snapshot = file.getCompound(ENTITY_DATA).copy();
		prepareCopy(snapshot);
		// Entity.load registers the loaded UUID on its scoreboard team, even before it is spawned.
		String team = snapshot.getString("Team");
		snapshot.remove("Team");
		Entity copy = EntityType.loadEntityRecursive(snapshot, level, entity -> entity);
		if (!(copy instanceof LivingEntity living) || !canRecord(living))
			return null;
		// Serialize through the entity so migrated surgical assemblies are stored in their current format.
		CompoundTag current = snapshot(living);
		if (current == null)
			return null;
		if (canReleaseDirectly(living)) {
			if (snapshot.contains("Health", Tag.TAG_ANY_NUMERIC))
				current.putFloat("Health", Math.min(snapshot.getFloat("Health"), living.getMaxHealth()));
			if (!team.isEmpty())
				current.putString("Team", team);
		}
		ItemStack bound = blank.copy();
		CBItemData.edit(bound, data -> data.put(ENTITY_DATA, current));
		return bound;
	}

	private static boolean canRecord(LivingEntity entity) {
		if (!entity.isAlive() || entity.isSpectator())
			return false;
		// As in the dish, Mob excludes living utility entities such as Create packages.
		return canReleaseDirectly(entity) || entity instanceof Player
			|| entity instanceof Mob && !(entity instanceof SlimeBionicEntity);
	}

	@Nullable
	private static CompoundTag snapshot(LivingEntity source) {
		LivingEntity body = canReleaseDirectly(source) ? source : biologicalTemplate(source);
		CompoundTag tag = new CompoundTag();
		if (body == null || !body.saveAsPassenger(tag))
			return null;
		// A fresh Devourer defaults to a mimic, even when the recorded donor was cured.
		if (body != source)
			tag.putBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG, false);
		prepareCopy(tag);
		return tag;
	}

	@Nullable
	private static LivingEntity biologicalTemplate(LivingEntity source) {
		// Never serialize a player's entity data or copy a donor's inventory and ownership.
		GameProfile player;
		if (source instanceof Player target)
			player = target.getGameProfile();
		else if (source instanceof PlayerMimicEntity target)
			player = target.getImitatedPlayer();
		else {
			MimicProfile profile = MimicProfile.capture(source);
			return profile == null ? null : profile.createBiologicalEntity(source.level());
		}
		if (player == null)
			return null;
		PlayerMimicEntity mimic = CBEntityTypes.PLAYER_MIMIC.get().create(source.level());
		if (mimic == null)
			return null;
		mimic.setImitatedPlayer(player);
		return mimic.getImitatedPlayer() == null ? null : mimic;
	}

	private static boolean canReleaseDirectly(LivingEntity entity) {
		if (entity instanceof Player)
			return false;
		// Curing changes a bionic body's mimic flag, but preserves its assembly and source form.
		return entity instanceof SlimeBionicEntity bionic
			? bionic.getAssembly() != null : SlimeMimicHandler.isSlimeMimic(entity);
	}

	private static void prepareCopy(CompoundTag data) {
		// Identity and world links belong to the original. The snapshot represents only the clicked creature.
		for (String field : List.of("UUID", "Pos", "Motion", "Passengers", "Leash", "FallDistance",
			"OnGround", "PortalCooldown"))
			data.remove(field);
	}

	private static InteractionResult failedPlacement(@Nullable Player player) {
		if (player != null)
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.release_failed"), true);
		return InteractionResult.FAIL;
	}
}
