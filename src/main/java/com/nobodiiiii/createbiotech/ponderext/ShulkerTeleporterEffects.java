package com.nobodiiiii.createbiotech.ponderext;

import java.util.List;

import com.nododiiiii.ponderer.runtime.api.RuntimeEngine;
import com.nododiiiii.ponderer.runtime.api.StepBuildContext;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.equipment.clipboard.ClipboardContent;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides.ClipboardType;

import net.createmod.catnip.math.Pointing;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

final class ShulkerTeleporterEffects {
    private ShulkerTeleporterEffects() {}

    static void install(RuntimeEngine engine) {
        engine.steps().registerJava("create_biotech:java/shulker_teleporter/paste_addresses",
            "用已书写的剪贴板粘贴地址", ShulkerTeleporterEffects::showClipboardPaste);
    }

    private static void showClipboardPaste(StepBuildContext ctx) {
        ItemStack clipboard = AllBlocks.CLIPBOARD.asStack();
        List<ClipboardEntry> addresses = List.of(
            new ClipboardEntry(false, Component.literal("111")),
            new ClipboardEntry(false, Component.literal("222")));
        clipboard.set(AllDataComponents.CLIPBOARD_CONTENT,
            new ClipboardContent(ClipboardType.WRITTEN, List.of(addresses), false));
        ctx.builder().overlay().showControls(new Vec3(0.5d, 4.0d, 2.5d), Pointing.DOWN, 60)
            .leftClick().withItem(clipboard);
    }
}
