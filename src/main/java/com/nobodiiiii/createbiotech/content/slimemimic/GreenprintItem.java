package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.capturenet.CaptureNetItem;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllDataComponents;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

public class GreenprintItem extends Item {
	public GreenprintItem(Properties properties) {
		super(properties);
	}

	static ItemStack create(String owner, String file) {
		ItemStack result = new ItemStack(CBItems.GREENPRINT.get());
		result.set(AllDataComponents.SCHEMATIC_OWNER, owner);
		result.set(AllDataComponents.SCHEMATIC_FILE, file);
		return result;
	}

	public static boolean isBound(ItemStack stack) {
		return stack.is(CBItems.GREENPRINT.get()) && stack.has(AllDataComponents.SCHEMATIC_OWNER)
			&& stack.has(AllDataComponents.SCHEMATIC_FILE);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		lines.add(isBound(stack)
			? Component.literal(stack.get(AllDataComponents.SCHEMATIC_FILE)).withStyle(ChatFormatting.GOLD)
			: Component.translatable("message.create_biotech.greenprint.invalid").withStyle(ChatFormatting.RED));
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		return new InteractionResultHolder<>(activate(player, hand, null), player.getItemInHand(hand));
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		// The table and culture chamber get their normal block interaction first.
		return activate(context.getPlayer(), context.getHand(), context);
	}

	static InteractionResult activate(@Nullable Player player, InteractionHand hand, @Nullable UseOnContext context) {
		if (player == null || player.isSpectator() || hand != InteractionHand.MAIN_HAND)
			return InteractionResult.PASS;
		if (player instanceof ServerPlayer server) {
			ItemStack stack = player.getItemInHand(hand);
			try {
				byte[] data = GreenprintFiles.readUploaded(stack);
				if (server.isCreative() && server.isShiftKeyDown()) {
					Mob body = GreenprintData.createForRelease(GreenprintFiles.decode(data), server.serverLevel());
					if (!release(server, body, context))
						server.displayClientMessage(Component.translatable("message.create_biotech.greenprint.release_failed"), true);
				} else {
					CBPackets.sendToPlayer(new GreenprintOpenPacket(0,
						Component.literal(stack.get(AllDataComponents.SCHEMATIC_FILE)), data), server);
				}
			} catch (IOException | RuntimeException e) {
				server.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid"), true);
			}
		}
		return InteractionResult.sidedSuccess(player.level().isClientSide);
	}

	private static boolean release(ServerPlayer player, Mob body, @Nullable UseOnContext context) {
		ServerLevel level = player.serverLevel();
		Vec3 origin;
		if (context == null) {
			origin = player.position().add(player.getLookAngle().scale(1.5));
		} else {
			BlockPos pos = context.getClickedPos();
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty())
				pos = pos.relative(context.getClickedFace());
			origin = Vec3.atBottomCenterOf(pos);
		}
		float yaw = player.getYRot() + 180;
		body.moveTo(origin, yaw, 0);
		body.setYBodyRot(yaw);
		body.setYHeadRot(yaw);
		body.yBodyRotO = body.yHeadRotO = yaw;
		body.setHealth(body.getMaxHealth());
		if (!CaptureNetItem.findReleasePosition(body, level, origin, player))
			return false;
		body.setOldPosAndRot();
		if (!level.addFreshEntity(body))
			return false;
		level.gameEvent(player, GameEvent.ENTITY_PLACE, body.position());
		return true;
	}
}
