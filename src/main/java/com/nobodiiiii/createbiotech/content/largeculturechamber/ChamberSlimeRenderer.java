package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.Map;
import java.util.UUID;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureRenderer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

/** Both freshly transformed cubes and already living slimes use the same trip through the hatch. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class ChamberSlimeRenderer {
	private static final Map<UUID, CultureChamberCoreBlockEntity> GATHERING = new MapMaker().weakValues().makeMap();

	private ChamberSlimeRenderer() {}

	static void track(CultureChamberCoreBlockEntity chamber) {
		for (UUID id : chamber.slimeBatch().ids())
			GATHERING.put(id, chamber);
	}

	static void untrack(CultureChamberCoreBlockEntity chamber) {
		if (chamber.slimeBatch().live())
			for (UUID id : chamber.slimeBatch().ids())
				GATHERING.remove(id, chamber);
	}

	@SubscribeEvent
	public static void renderResident(RenderLivingEvent.Pre<?, ?> event) {
		if (GATHERING.isEmpty() || !(event.getEntity() instanceof Slime slime) || !slime.isAlive())
			return;
		var chamber = GATHERING.get(slime.getUUID());
		if (chamber == null || chamber.getLevel() != slime.level() || chamber.isRemoved())
			return;
		float partial = event.getPartialTick();
		if (render(chamber, slime.getUUID(), slime.getPosition(partial), slime.getSize(), slime.getYRot(),
			partial, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight()))
			event.setCanceled(true);
	}

	public static boolean render(SlimeMimicCubeEntity fragment, float partialTick, PoseStack pose,
		MultiBufferSource buffer, int light) {
		var core = fragment.chamberCore();
		if (core == null || !(fragment.level().getBlockEntity(core) instanceof CultureChamberCoreBlockEntity be))
			return false;
		return render(be, fragment.getUUID(), fragment.position(), fragment.slimeSize(), fragment.getYRot(),
			partialTick, pose, buffer, light);
	}

	private static boolean render(CultureChamberCoreBlockEntity be, UUID id, Vec3 origin, int size, float yaw,
		float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
		var anchor = be.anchor();
		ChamberSlimeBatch batch = be.slimeBatch();
		if (batch == null)
			return false;
		int index = batch.index(id);
		if (index < 0)
			return false;
		float time = be.releaseTime(partialTick);
		if (time >= CultureChamberCoreBlockEntity.RELEASE_TICKS - 1)
			return true;
		float phase = (index * 2.4f) + be.animationTime(partialTick) * (Mth.TWO_PI * 2 / 64);
		float travel = ChamberGrowthPulse.smooth(index % 4 * .55f, ChamberSlimeBatch.GATHER_TICKS,
			batch.gatherTime(partialTick));
		// Center short rows independently. Each footprint gets room to wobble inside the opening.
		int columns = Mth.ceil(Math.sqrt(batch.count()));
		int rows = Math.ceilDiv(batch.count(), columns);
		int row = index / columns;
		int rowLength = Math.min(columns, batch.count() - row * columns);
		float spacing = .94f / columns;
		float x = (index % columns - (rowLength - 1) * .5f) * spacing;
		float z = (row - (rows - 1) * .5f) * spacing;
		float side = MachineCreatureRenderer.restingSlimeSide(size, false);
		float packed = Math.min(side, spacing * .87f);
		float width = Mth.lerp(travel, side, packed);
		float settle = ChamberGrowthPulse.smooth(CultureChamberCoreBlockEntity.OPEN_TICKS,
			CultureChamberCoreBlockEntity.DROP_TICKS, time);
		float height = Mth.lerp(settle, width, Math.min(packed, ChamberSpace.WELL_HEIGHT * .96f));
		float hop = 4 * travel * (1 - travel) * (.16f + .05f * (index % 3));
		float aligned = Math.round(yaw / 90) * 90;
		pose.pushPose();
		try {
			pose.translate((anchor.getX() + .5 + x - origin.x) * travel,
				(anchor.getY() + ChamberSpace.FLOOR - origin.y) * travel + hop
					- LargeCultureChamberRenderer.descent(time, false),
				(anchor.getZ() + .5 + z - origin.z) * travel);
			pose.scale(width / side, height / side, width / side);
			float squish = Mth.sin(phase) * .13f * (1 - settle);
			MachineCreatureRenderer.renderSlime(pose, buffer, light, Mth.lerp(travel, yaw, aligned), size, squish);
		} finally {
			pose.popPose();
		}
		return true;
	}
}
