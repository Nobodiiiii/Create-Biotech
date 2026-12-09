package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.CreateBiotech;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStomachCocoaDrops {

	private static final TagKey<Block> COCOA_DROP_BLOCKS =
		BlockTags.create(CreateBiotech.asResource("frog_stomach_cocoa_drops"));

	private FrogStomachCocoaDrops() {}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		if (!(event.getLevel() instanceof ServerLevel level)
			|| !level.dimension().equals(FrogStomachDimensions.FROG_STOMACH)
			|| event.getHand() != InteractionHand.MAIN_HAND
			|| event.getEntity().isSpectator() || event.getUseBlock().isFalse())
			return;

		BlockPos pos = event.getPos();
		if (!level.getBlockState(pos).is(COCOA_DROP_BLOCKS) || FrogStomachMaterials.casingAt(level, pos) != null
			|| level.random.nextInt(67) != 0)
			return;

		ItemStack cocoaBeans = new ItemStack(Items.COCOA_BEANS);
		cocoaBeans.set(DataComponents.CUSTOM_NAME, Component.literal("\"")
			.append(Component.translatable(Items.COCOA_BEANS.getDescriptionId()))
			.append("\""));
		Block.popResourceFromFace(level, pos, event.getHitVec().getDirection(), cocoaBeans);
	}
}
