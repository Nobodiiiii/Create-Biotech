package com.nobodiiiii.createbiotech.ponderext;

import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberPonder;
import com.nododiiiii.ponderer.runtime.api.RuntimeEngine;
import net.minecraft.world.entity.EntityType;

/** Each action owns one animation. Timing, controls and block changes stay in the editable scene. */
final class CultureChamberCoreEffects {
    private static final String PREFIX = "create_biotech:java/culture_chamber_core/";

    private CultureChamberCoreEffects() {}

    static void install(RuntimeEngine engine) {
        engine.steps().registerJava(PREFIX + "cow", "装入牛的绿图", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Exchange(EntityType.COW)));
        engine.steps().registerJava(PREFIX + "sheep", "换上羊的绿图", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Exchange(EntityType.SHEEP)));
        engine.steps().registerJava(PREFIX + "polar_bear", "装入北极熊的绿图", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Exchange(EntityType.POLAR_BEAR)));
        engine.steps().registerJava(PREFIX + "sniffer", "装入嗅探兽的绿图", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Exchange(EntityType.SNIFFER)));
        engine.steps().registerJava(PREFIX + "ghast", "装入恶魂的绿图", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Exchange(EntityType.GHAST)));
        engine.steps().registerJava(PREFIX + "grow", "培养至长成", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Growth(false)));
        engine.steps().registerJava(PREFIX + "grow_partial", "培养至中途", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Growth(true)));
        engine.steps().registerJava(PREFIX + "remove", "取下绿图", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Exchange(null)));
        engine.steps().registerJava(PREFIX + "sheep_walk", "让羊走到舱前指定位置后停下", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.SheepWalk()));
        engine.steps().registerJava(PREFIX + "burst", "破舱后舒展并放出拟态生物", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Burst()));
        engine.steps().registerJava(PREFIX + "collect", "收集并排出史莱姆", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.Collect()));
        engine.steps().registerJava(PREFIX + "input", "通过物品舱口放入空纸箱", ctx ->
            ctx.builder().addInstruction(ChamberPonder::depositBox));
        engine.steps().registerJava(PREFIX + "output", "装箱并从漏斗输出", ctx ->
            ctx.builder().addInstruction(new ChamberPonder.BoxOutput()));
    }
}
