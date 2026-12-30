package com.nobodiiiii.createbiotech.content.surgery.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalModelRenderContext.CubeGeometry;
import com.nobodiiiii.createbiotech.foundation.render.EntityGeometry;

import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.CreeperModel;
import net.minecraft.client.model.GuardianModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.IronGolemModel;
import net.minecraft.client.model.PhantomModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.WardenModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * The three bundled surgical greenprints address cubes by number. Bake their adult vanilla
 * definitions directly, without the entity renderer, the shared model set or a texture scan.
 * The lists below give the exported order of the nodes, then cube order within each node.
 * In particular the transparent hats and the pillager's alternate folded arms never get ids.
 */
final class SurgicalPonderModel {
    private final String texture;
    private final List<Piece> pieces = new ArrayList<>();
    private final Map<String, Integer> firstCube = new HashMap<>();

    static SurgicalPonderModel bake(ResourceLocation type) {
        if (!type.getNamespace().equals("minecraft"))
            throw new IllegalArgumentException("Unknown surgical Ponder donor " + type);
        return switch (type.getPath()) {
            case "zombie" -> {
                var root = LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0), 64, 64).bakeRoot();
                AnimationUtils.animateZombieArms(root.getChild("left_arm"), root.getChild("right_arm"), false, 0, 0);
                yield new SurgicalPonderModel(root, "zombie/zombie",
                    "head", "body", "right_arm", "left_arm", "right_leg", "left_leg");
            }
            case "iron_golem" -> new SurgicalPonderModel(IronGolemModel.createBodyLayer().bakeRoot(), "iron_golem/iron_golem",
                "head", "right_arm", "left_leg", "left_arm", "right_leg", "body");
            case "pillager" -> new SurgicalPonderModel(IllagerModel.createBodyLayer().bakeRoot(), "illager/pillager",
                "head", "nose", "left_leg", "right_arm", "right_leg", "left_arm", "body");
            case "villager" -> new SurgicalPonderModel(LayerDefinition.create(VillagerModel.createBodyModel(), 64, 64).bakeRoot(),
                "villager/villager", "head", "nose", "left_leg", "right_leg", "arms", "body", "jacket");
            case "guardian" -> {
                var root = GuardianModel.createBodyLayer().bakeRoot();
                // GuardianModel.setupSpikes at zero age and zero extension retracts each spike
                // by 0.55 of its 8-pixel displacement. Leave the eye and random tail phase fixed.
                var head = root.getChild("head");
                for (int i = 0; i < 12; i++) {
                    var spike = head.getChild("spike" + i);
                    spike.x -= Math.signum(spike.x) * 4.4f;
                    spike.y -= Math.signum(spike.y - 16) * 4.4f;
                    spike.z -= Math.signum(spike.z) * 4.4f;
                }
                yield new SurgicalPonderModel(root, "guardian",
                    "head", "spike10", "spike11", "spike6", "spike7", "spike8", "spike9", "eye",
                    "tail0", "tail1", "tail2", "spike0", "spike1", "spike2", "spike3", "spike4", "spike5");
            }
            case "warden" -> new SurgicalPonderModel(WardenModel.createBodyLayer().bakeRoot(), "warden/warden",
                "left_leg", "right_leg", "body", "head", "right_tendril", "left_tendril",
                "right_arm", "left_arm", "left_ribcage", "right_ribcage");
            case "creeper" -> new SurgicalPonderModel(CreeperModel.createBodyLayer(CubeDeformation.NONE).bakeRoot(),
                "creeper/creeper", "head", "right_front_leg", "right_hind_leg", "left_hind_leg", "body", "left_front_leg");
            case "phantom" -> {
                var root = PhantomModel.createBodyLayer().bakeRoot();
                var body = root.getChild("body");
                for (String side : List.of("left", "right")) {
                    var wing = body.getChild(side + "_wing_base");
                    wing.zRot = 0;
                    wing.getChild(side + "_wing_tip").zRot = 0;
                }
                yield new SurgicalPonderModel(root, "phantom", "body", "head", "right_wing_base", "right_wing_tip",
                    "tail_base", "tail_tip", "left_wing_base", "left_wing_tip");
            }
            default -> throw new IllegalArgumentException("Unknown surgical Ponder donor " + type);
        };
    }

    private SurgicalPonderModel(ModelPart root, String texture, String... order) {
        this.texture = texture;
        // LivingEntityRenderer at yaw zero. The size-zero phantom also has a renderer offset.
        PoseStack pose = new PoseStack();
        pose.scale(1, -1, -1);
        if (texture.equals("illager/pillager") || texture.equals("villager/villager"))
            pose.scale(0.9375f, 0.9375f, 0.9375f);
        if (texture.equals("phantom")) pose.translate(0, 1.3125f, 0.1875f);
        pose.translate(0, -1.501f, 0);

        Map<String, List<Piece>> nodes = new HashMap<>();
        root.visit(pose, (frame, path, index, cube) -> {
            String name = path.substring(path.lastIndexOf('/') + 1);
            nodes.computeIfAbsent(name, ignored -> new ArrayList<>())
                .add(new Piece(name, cube, new Matrix4f(frame.pose())));
        });
        for (String name : order) {
            var group = nodes.get(name);
            if (group == null)
                throw new IllegalStateException("Missing fixed Ponder part " + texture + "/" + name);
            firstCube.put(name, pieces.size());
            pieces.addAll(group);
        }
    }

    int count() { return pieces.size(); }
    int part(String name) { return firstCube.get(name); }
    CubeGeometry cube(int id) { return pieces.get(id).geometry(id); }

    void draw(int id, PoseStack pose, MultiBufferSource buffer, boolean original) {
        Piece piece = pieces.get(id);
        pose.mulPose(piece.frame);
        if (original) SurgicalPonderSkin.draw(texture, piece.name, piece.cube, pose, buffer);
        else SurgicalPonderSkin.drawSlime(piece.bounds, pose, buffer);
    }

    private static final class Piece {
        final String name;
        final ModelPart.Cube cube;
        final Matrix4f frame;
        final EntityGeometry.Bounds bounds;

        Piece(String name, ModelPart.Cube cube, Matrix4f frame) {
            this.name = name;
            this.cube = cube;
            this.frame = frame;
            // Cube.min/max omit CubeDeformation (e.g. the golem waist). Measure locally
            // before applying any rotations so the eight corners remain an oriented box.
            var collector = EntityGeometry.Collector.boundsOnly();
            cube.compile(new PoseStack().last(), collector, 0, OverlayTexture.NO_OVERLAY, -1);
            if (!collector.hasVertices())
                throw new IllegalStateException("Empty fixed Ponder cube in " + name);
            bounds = collector.bounds();
        }

        CubeGeometry geometry(int id) {
            List<Vec3> corners = new ArrayList<>(8);
            for (int i = 0; i < 8; i++) {
                Vector3f point = frame.transformPosition(
                    (i & 1) == 0 ? bounds.minX() : bounds.maxX(),
                    (i & 2) == 0 ? bounds.minY() : bounds.maxY(),
                    (i & 4) == 0 ? bounds.minZ() : bounds.maxZ(), new Vector3f());
                corners.add(new Vec3(point));
            }
            return new CubeGeometry(id, corners, List.of(), List.of(), name.equals("head"), Set.of(name), Set.of());
        }
    }
}
