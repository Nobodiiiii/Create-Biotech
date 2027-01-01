package com.nobodiiiii.createbiotech.ponderext;

import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberPonder;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.catnip.gui.element.ScreenElement;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.Vec3;
import com.nododiiiii.ponderer.runtime.api.RuntimeEngine;
import com.nododiiiii.ponderer.runtime.api.PonderActions;
import com.nododiiiii.ponderer.runtime.api.StepBuildContext;
import com.nododiiiii.ponderer.runtime.spi.IngredientResolver;

/** Author-owned compiled effects. The Ponderer exporter does not overwrite this class. */
final class PetriDishEffects {
    private static final BlockPos FAN_POS = new BlockPos(3, 1, 6);

    // Remaining waits after the potion splashes: 78 + 90 + 20 + 90 ticks.
    private static final int REGENERATION_PARTICLE_TICKS = 278;

    private PetriDishEffects() {}

    static void install(RuntimeEngine engine) {
        engine.steps().registerJava("create_biotech:java/petri_dish/mixing", "搅拌史莱姆并播放音效", PetriDishEffects::mixSlime);
        engine.steps().registerJava("create_biotech:java/petri_dish/split", "拟态牛分裂为活体史莱姆", ctx ->
            ctx.builder().addInstruction(ChamberPonder.splitMimic(EntityType.COW)));
        engine.steps().registerJava("create_biotech:java/petri_dish/1", "投掷再生药水", PetriDishEffects::applyRegeneration);
        engine.steps().registerJava("create_biotech:java/petri_dish/2", "启动鼓风机", PetriDishEffects::startFan);
        engine.steps().registerJava("create_biotech:java/petri_dish/3", "刷新鼓风机前方方块", PetriDishEffects::refreshFan);
    }

    private static void mixSlime(StepBuildContext ctx) {
        var scene = ctx.builder();
        scene.idle(20);
        // Match Create's MIXING sound at 64 RPM: both layers every other tick.
        for (int cycle = 0; cycle < 23; cycle++) {
            PonderActions.playSound(scene, "minecraft:block.gilded_blackstone.break", 0.75f * 0.125f, 0.5f, "blocks");
            PonderActions.playSound(scene, "minecraft:block.netherrack.break", 0.75f * 0.125f, 0.5f, "blocks");
            scene.idle(2);
        }
        scene.idle(4);
    }

    // show_controls stores item NBT as custom data. Supply the actual potion component for its tint.
    static final IngredientResolver INGREDIENTS = new IngredientResolver() {
        @Override
        public boolean isAvailable() { return true; }

        @Override
        public ScreenElement resolve(String id) {
            if (!"create_biotech:ponder/splash_potion/regeneration".equals(id)) return null;
            var stack = regenerationPotion();
            return (graphics, x, y) -> graphics.renderItem(stack, x, y);
        }
    };

    private static ItemStack regenerationPotion() {
        return PotionContents.createItemStack(Items.SPLASH_POTION, Potions.REGENERATION);
    }

    private static void applyRegeneration(StepBuildContext ctx) {
        var scene = ctx.builder();
        ElementLink<EntityElement> regenerationPotion = scene.world().createEntity(level -> {
            ThrownPotion potion = new ThrownPotion(level, 3.5, 2.5, 3.5);
            potion.setItem(regenerationPotion());
            potion.setDeltaMovement(0.0, -0.12, 0.0);
            potion.setNoGravity(true);
            potion.noPhysics = true;
            return potion;
        });
        scene.idle(12);
        scene.world().modifyEntity(regenerationPotion, Entity::discard);
        ColorParticleOption regenerationParticles =
            ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0.8f, 0.36f, 0.67f);
        scene.effects().emitParticles(
            new Vec3(3.5, 1.05, 3.5),
            scene.effects().particleEmitterWithinBlockSpace(regenerationParticles, new Vec3(0.0, 0.08, 0.0)),
            24.0f,
            1
        );
        scene.effects().emitParticles(
            new Vec3(3.5, 1.05, 3.5),
            scene.effects().particleEmitterWithinBlockSpace(regenerationParticles, new Vec3(0.0, 0.08, 0.0)),
            1.0f,
            REGENERATION_PARTICLE_TICKS
        );
        scene.world().modifyEntities(Villager.class,
            villager -> villager.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 300, 0)));
    }

    private static void startFan(StepBuildContext ctx) {
        var world = new CreateSceneBuilder(ctx.builder()).world();
        var select = ctx.util().select();
        var smallCog = FAN_POS.south();
        float speed = -32.0f;
        world.setKineticSpeed(select.fromTo(FAN_POS, smallCog), speed);
        world.setKineticSpeed(select.position(smallCog.west().below()), -speed / 2);
    }

    private static void refreshFan(StepBuildContext ctx) {
        var scene = ctx.builder();
        scene.world().modifyBlockEntity(
            FAN_POS,
            EncasedFanBlockEntity.class,
            EncasedFanBlockEntity::blockInFrontChanged
        );
    }


}
