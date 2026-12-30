package com.nobodiiiii.createbiotech.content.surgery.client;

import java.io.IOException;
import java.util.function.Function;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.foundation.render.EntityGeometry;
import com.nobodiiiii.createbiotech.foundation.render.SlimeShellRenderType;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.SlimeModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** A fixed model needs the matching vanilla UV layout, even when a CEM pack replaces the PNG. */
final class SurgicalPonderSkin extends SimpleTexture {
    private static final ModelPart CORE = SlimeModel.createInnerBodyLayer().bakeRoot().getChild("cube");
    private static final ModelPart SHELL = SlimeModel.createOuterBodyLayer().bakeRoot().getChild("cube");
    // Load on first draw, never while building the scene for a tooltip. TextureManager owns
    // the finite set of aliases and calls this same loader again on resource reload.
    private static final Function<String, ResourceLocation> TEXTURE = Util.memoize(path -> {
        var id = CreateBiotech.asResource("textures/ponder/surgery/" + path + ".png");
        Minecraft.getInstance().getTextureManager().register(id, new SurgicalPonderSkin(path));
        return id;
    });

    private SurgicalPonderSkin(String path) {
        super(ResourceLocation.withDefaultNamespace("textures/entity/" + path + ".png"));
    }

    @Override
    protected TextureImage getTextureImage(ResourceManager ignored) {
        var vanilla = Minecraft.getInstance().getVanillaPackResources().asProvider();
        try (var stream = vanilla.getResourceOrThrow(location).open()) {
            return new TextureImage(null, NativeImage.read(stream));
        } catch (IOException error) {
            return new TextureImage(error);
        }
    }

    static void draw(String texture, String part, ModelPart.Cube cube, PoseStack pose, MultiBufferSource buffer) {
        cube.compile(pose.last(), buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE.apply(texture))),
            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        if (texture.equals("villager/villager")) {
            var clothes = RenderType.entityCutoutNoCullZOffset(TEXTURE.apply("villager/type/plains"));
            cube.compile(pose.last(), buffer.getBuffer(clothes), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        } else if (texture.equals("phantom") && part.equals("head")) {
            var eyes = RenderType.eyes(TEXTURE.apply("phantom_eyes"));
            cube.compile(pose.last(), buffer.getBuffer(eyes), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        } else if (texture.equals("warden/warden") && (part.endsWith("_arm") || part.equals("head") || part.endsWith("_leg"))) {
            var glow = RenderType.entityTranslucentEmissive(TEXTURE.apply("warden/warden_bioluminescent_layer"));
            cube.compile(pose.last(), buffer.getBuffer(glow), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);
        }
    }

    /** Only the three solid tabletop actors use the gel view. The caller owns the pose frame. */
    static void drawSlime(EntityGeometry.Bounds bounds, PoseStack pose, MultiBufferSource buffer) {
        var texture = TEXTURE.apply("slime/slime");
        pose.translate(bounds.centerX(), bounds.centerY(), bounds.centerZ());
        pose.pushPose();
        pose.scale(2 * bounds.sizeX(), 2 * bounds.sizeY(), 2 * bounds.sizeZ());
        pose.translate(0, -20 / 16f, 0);
        CORE.render(pose, buffer.getBuffer(RenderType.entityCutoutNoCull(texture)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.scale(shellSize(bounds.sizeX()), shellSize(bounds.sizeY()), shellSize(bounds.sizeZ()));
        pose.translate(0, -20 / 16f, 0);
        SHELL.render(pose, SlimeShellRenderType.buffer(buffer, texture), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
    }

    private static float shellSize(float span) {
        return 2 * (span - Math.min(1 / 256f, span / 16));
    }
}
