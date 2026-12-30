package com.nobodiiiii.createbiotech.ponderext;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

import com.mojang.logging.LogUtils;

import com.nododiiiii.ponderer.runtime.api.RuntimeEngine;
import com.nododiiiii.ponderer.runtime.api.StepBuildContext;
import com.nododiiiii.ponderer.runtime.api.StepType;
import com.nododiiiii.ponderer.runtime.api.StepCodec;
import com.nobodiiiii.createbiotech.content.petridish.PetriDishBlockEntity;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalPonderActors;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalPonderInterfaces;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalPonderHighlight;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.nobodiiiii.createbiotech.foundation.item.CBItemData;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Compiled model effects; all narration and timing remain editable JavaScene data. */
final class SurgicalTableEffects {
    private static final String PREFIX = "create_biotech:java/surgical_table/";
    private static final String ACTORS = "create_biotech:surgical_table.actors";

    private SurgicalTableEffects() {}

    static void install(RuntimeEngine engine) {
        SurgicalTraitPonderEffects.install(engine);
        engine.steps().register(PREFIX + "highlight_parts", new StepType<SurgicalPonderHighlight.Spec>() {
            @Override public StepCodec<SurgicalPonderHighlight.Spec> codec() { return SurgicalPonderHighlight.CODEC; }
            @Override public String editorLabel() { return "自动计算并高亮手术部件"; }
            @Override public void build(SurgicalPonderHighlight.Spec parameters, StepBuildContext ctx) {
                actors(ctx).ifPresent(actors -> SurgicalPonderHighlight.schedule(ctx.builder(), actors, parameters));
            }
        });
        // The 100-tick irreversible warning has five ticks of native fade on each end.
        engine.steps().registerJava(PREFIX + "highlight_zombie", "高亮僵尸供体全身", ctx ->
            actors(ctx).ifPresent(actors -> SurgicalPonderHighlight.schedule(ctx.builder(),
                PonderPalette.BLUE, 110, actors::zombieHighlightCorners, false)));
        engine.steps().registerJava(PREFIX + "prepare", "准备手术演示模型", ctx -> actors(ctx));
        engine.steps().registerJava(PREFIX + "clear_petri_dish", "清空培养完成的史莱姆培养皿", ctx ->
            ctx.builder().world().modifyBlockEntity(new BlockPos(0, 1, 7), PetriDishBlockEntity.class,
                PetriDishBlockEntity::clearContent));
        register(engine, "empty", "清空演示台面", actors -> actors.setStage(0));
        register(engine, "place_zombie", "放置僵尸供体", actors -> actors.setStage(1));
        register(engine, "place_golem", "放置铁傀儡供体", actors -> actors.setStage(2));
        register(engine, "place_pillager", "放置掠夺者供体", SurgicalPonderActors::placePillager);
        register(engine, "original_appearance", "显示供体原本外观", actors -> actors.setSourceAppearance(true));
        register(engine, "slime_appearance", "恢复手术外观", actors -> actors.setSourceAppearance(false));
        register(engine, "hide_result", "让演示成品退场", SurgicalPonderActors::hideIntroResult);
        register(engine, "clear_mimic", "清除演示拟态实体", SurgicalPonderActors::hideResult);
        register(engine, "pack_body", "收起台面上的仿生体", SurgicalPonderActors::packBody);
        register(engine, "return_to_table", "将成品放回台面", actors -> { actors.hideResult(); actors.unpackBody(); actors.setStage(10); });
        engine.steps().registerJava(PREFIX + "cut_arm", "剪开僵尸肩部连接", ctx -> move(ctx, 3, 22));
        register(engine, "pick_up_arm", "收起旧手臂", SurgicalPonderActors::pickUpOldArm);
        engine.steps().registerJava(PREFIX + "place_arm_hint", "展示装有旧手臂的纸箱", ctx ->
            actors(ctx).ifPresent(actors -> {
                ItemStack box = previewBox(actors.createOldArmPreview());
                ctx.builder().overlay().showControls(new Vec3(1.8, 3, 5.2), Pointing.DOWN, 40).rightClick().withItem(box);
            }));
        register(engine, "move_arm", "在台面边缘放下旧手臂", SurgicalPonderActors::placeOldArm);
        engine.steps().registerJava(PREFIX + "cut_donor", "剪下铁傀儡手臂", ctx -> move(ctx, 5, 16));
        engine.steps().registerJava(PREFIX + "glue_arm", "移动替换手臂到肩部", ctx -> move(ctx, 6, 40));
        register(engine, "finish_glue_arm", "固定替换手臂", actors -> actors.setStage(7));
        engine.steps().registerJava(PREFIX + "cut_legs", "剪下掠夺者双腿", ctx -> move(ctx, 8, 15));
        engine.steps().registerJava(PREFIX + "glue_legs", "移动供体双腿到小腿位置", ctx -> move(ctx, 9, 40));
        register(engine, "finish_glue_legs", "固定替换小腿", actors -> actors.setStage(10));
        register(engine, "assembled", "恢复已替换手臂的台面", actors -> { actors.placePillager(); actors.setStage(10); });
        engine.steps().registerJava(PREFIX + "release_hopping", "释放无关节成品并演示跳跃", ctx -> release(ctx, false));
        engine.steps().registerJava(PREFIX + "release_walking", "释放成品并演示转头行走挥击", ctx -> release(ctx, true));
        engine.steps().registerJava(PREFIX + "result_intro", "让仿生生物入场并攻击盔甲架", ctx ->
            actors(ctx).ifPresent(actors -> {
                ctx.builder().addInstruction(s -> actors.showIntroResult());
                bindTarget(ctx, actors, "intro_target");
            }));
        engine.steps().registerJava(PREFIX + "pack_result_for_stats", "把演示成品装箱并填入属性页", SurgicalTableEffects::packResultForStats);
    }

    private static void register(RuntimeEngine engine, String id, String label, Consumer<SurgicalPonderActors> action) {
        engine.steps().registerJava(PREFIX + id, label, ctx ->
            actors(ctx).ifPresent(actors -> ctx.builder().addInstruction(s -> action.accept(actors))));
    }

    private static Optional<SurgicalPonderActors> actors(StepBuildContext ctx) {
        return prepare(ctx, ACTORS, SurgicalPonderActors.class, SurgicalPonderActors::new, actors ->
            ctx.builder().addInstruction(scene -> {
                actors.reset(scene);
                scene.addElement(actors);
            }));
    }

    // Ponder compiles these steps even for an inventory tooltip. If a mod has changed the
    // vanilla layer definitions themselves, skip just that actor group and keep the narration.
    static <T> Optional<T> prepare(StepBuildContext ctx, String key, Class<T> type,
                                   Function<PonderLevel, T> factory, Consumer<T> onReady) {
        Object value = ctx.state().computeIfAbsent(key, ignored -> {
            T actors;
            try {
                actors = factory.apply(ctx.builder().getScene().getWorld());
            } catch (RuntimeException error) {
                LogUtils.getLogger().warn("Skipping unavailable surgical Ponder models for {}", key, error);
                return Boolean.FALSE; // Do not reattempt the same failed bake on every instruction.
            }
            // Ponder clears elements on begin/replay, so schedule their attachment for playback.
            onReady.accept(actors);
            return actors;
        });
        return type.isInstance(value) ? Optional.of(type.cast(value)) : Optional.empty();
    }

    private static void move(StepBuildContext ctx, int stage, int ticks) {
        actors(ctx).ifPresent(actors -> ctx.builder().addInstruction(new TickingInstruction(false, ticks) {
            @Override protected void firstTick(PonderScene scene) { actors.startMovement(stage); }
            @Override public void tick(PonderScene scene) {
                super.tick(scene);
                actors.setMovement(1 - remainingTicks / (float) totalTicks);
            }
        }));
    }

    private static void release(StepBuildContext ctx, boolean articulated) {
        actors(ctx).ifPresent(actors -> {
            ctx.builder().addInstruction(s -> actors.releaseResult(articulated));
            bindTarget(ctx, actors, articulated ? "strike_target" : "contact_target");
        });
    }

    private static void bindTarget(StepBuildContext ctx, SurgicalPonderActors actors, String target) {
        for (var link : ctx.entities().getOrDefault(target, List.of())) {
            ctx.builder().world().modifyEntity(link, entity -> {
                if (entity instanceof ArmorStand stand) actors.approachTarget(stand);
            });
        }
    }

    private static void packResultForStats(StepBuildContext ctx) {
        actors(ctx).ifPresent(actors -> ctx.builder().addInstruction(scene -> {
            ItemStack box = previewBox(actors.result());
            actors.hideResult();
            SurgicalPonderInterfaces.setCapturedBox(scene, box);
        }));
    }

    private static ItemStack previewBox(SlimeBionicEntity entity) {
        ItemStack box = new ItemStack(CBItems.LARGE_CARDBOARD_BOX.get());
        CompoundTag snapshot = entity.saveWithoutId(new CompoundTag());
        snapshot.putString("id", EntityType.getKey(entity.getType()).toString());
        SurgicalPonderInterfaces.useSourceAppearance(snapshot);
        // The scene owns this snapshot. Gameplay capture runs on the server.
        CBItemData.edit(box, tag -> {
            tag.put("CapturedEntity", snapshot);
            tag.putString("CapturedEntityDescId", entity.getType().getDescriptionId());
            tag.putFloat("CapturedEntityHealth", entity.getHealth());
        });
        return box;
    }
}
