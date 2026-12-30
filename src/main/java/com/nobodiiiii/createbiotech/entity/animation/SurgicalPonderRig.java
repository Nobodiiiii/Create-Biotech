package com.nobodiiiii.createbiotech.entity.animation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalModelRenderContext.CubeGeometry;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Member;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.ResolvedLimb;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.SourceState;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Transform;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.WingHinge;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.phys.Vec3;

/** The trait scene has one fixed phantom donor. Never sample a world renderer for its wings. */
public final class SurgicalPonderRig extends SlimeBionicAnimator.Rig {
    private final List<CubeGeometry> phantom;
    private final Map<Integer, WingHinge> hinges = new HashMap<>();

    public SurgicalPonderRig(SurgicalAssembly assembly, List<SourceState> sources, List<CubeGeometry> phantom) {
        super(assembly, sources, BionicRigBuilder.resolveLimbs(assembly, sources));
        this.phantom = phantom;
    }

    @Override
    Transform wingTransform(int index, ResolvedLimb limb, Member wing, SlimeBionicAnimations.Context context,
                            Transform parent) {
        var hinge = hinges.computeIfAbsent(index, ignored -> hinge(limb, wing));
        // PhantomModel.setupAnim, measured from the scene's flat rest pose.
        float phase = context.ageInTicks() * Phantom.FLAP_DEGREES_PER_TICK * Mth.DEG_TO_RAD;
        double angle = Mth.cos(phase) * (limb.arm().left() ? 16 : -16);
        var flap = SurgicalCubeRotation.around(hinge.end().subtract(hinge.start()), angle);
        return parent.rotateAround(parent.apply(hinge.start()), BionicPoseSolver.conjugate(parent.rotation(), flap));
    }

    private WingHinge hinge(ResolvedLimb limb, Member wing) {
        var original = phantom.get(wing.cube()).corners();
        var installed = BionicRigBuilder.box(sources, wing).points();
        Vec3 origin = BionicAttackGeometryBaker.transformCubePoint(Vec3.ZERO, original, installed);
        Vec3 axis = BionicAttackGeometryBaker.transformCubePoint(SlimeBionicAnimator.BODY_SPACE.modelZ(),
            original, installed).subtract(origin).normalize();
        return BionicAnimatorClient.wingHinge(BionicRigBuilder.box(sources, limb.anchor()),
            BionicRigBuilder.box(sources, limb.parent()), axis, limb.pivot());
    }
}
