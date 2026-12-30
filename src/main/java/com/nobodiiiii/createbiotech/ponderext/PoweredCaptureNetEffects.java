package com.nobodiiiii.createbiotech.ponderext;

import com.nobodiiiii.createbiotech.content.capturenet.PoweredCaptureNetBlockEntity;
import com.nododiiiii.ponderer.runtime.api.RuntimeEngine;
import com.nododiiiii.ponderer.runtime.api.StepBuildContext;
import net.minecraft.core.BlockPos;

final class PoweredCaptureNetEffects {
    private static final BlockPos ARM = new BlockPos(3, 2, 3);

    private PoweredCaptureNetEffects() {}

    static void install(RuntimeEngine engine) {
        engine.steps().registerJava("create_biotech:java/powered_capture_net/swing",
            "动力捕捉网向目标挥网", PoweredCaptureNetEffects::swing);
    }

    private static void swing(StepBuildContext ctx) {
        var targets = ctx.entities().get("capture.target");
        if (targets == null || targets.isEmpty())
            return;
        // Bind this swing to the most recently placed target before the next one is added.
        var target = targets.getLast();
        ctx.builder().addInstruction(scene -> {
            if (!(scene.getWorld().getBlockEntity(ARM) instanceof PoweredCaptureNetBlockEntity arm))
                return;
            var element = scene.resolve(target);
            if (element == null)
                return;
            // JavaScene places this arm after the structure's virtual block entities are loaded.
            arm.markVirtual();
            element.ifPresent(entity -> arm.startVirtualSwing(entity.getBoundingBox()));
        });
    }
}
