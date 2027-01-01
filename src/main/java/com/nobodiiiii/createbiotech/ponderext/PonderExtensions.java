package com.nobodiiiii.createbiotech.ponderext;

import com.nododiiiii.ponderer.runtime.api.RuntimeEngine;
import com.nododiiiii.ponderer.runtime.spi.IngredientResolver;
import com.nododiiiii.ponderer.scene.DslScene;

import java.util.List;

/** Handwritten extension point. Created once; never overwritten by the exporter. */
public final class PonderExtensions {
    public static final IngredientResolver PETRI_DISH_INGREDIENTS = PetriDishEffects.INGREDIENTS;

    private PonderExtensions() {}
    public static void install(RuntimeEngine engine) {
        ButterCatEngineEffects.install(engine);
        CreeperBlastChamberEffects.install(engine);
        CultureChamberCoreEffects.install(engine);
        ExperiencePumpOrbEffects.install(engine);
        PowerBeltConnectorEffects.install(engine);
        PoweredCaptureNetEffects.install(engine);
        MagmaBeltConnectorEffects.install(engine);
        ShulkerPackagerEffects.install(engine);
        ShulkerTeleporterEffects.install(engine);
        PetriDishEffects.install(engine);
        SquidPrinterEffects.install(engine);
        AllayPortEffects.install(engine);
        UniversalJointEffects.install(engine);
        EnchantmentLineEffects.install(engine);
        SurgicalTableEffects.install(engine);
    }

    /** Item bindings cover whole documents. Publish only the dish's haunting segment to the chamber. */
    public static List<DslScene> petriDishScenes(DslScene dish) {
        for (var segment : dish.scenes) {
            if (!"s_e7373".equals(segment.id)) continue;
            var shared = new DslScene();
            shared.id = "create_biotech:culture_chamber_core_haunting";
            shared.items = List.of("create_biotech:culture_chamber_core");
            shared.title = segment.title;
            shared.structures = dish.structures;
            shared.tags = dish.tags;
            shared.editable = false; // Edit once in the Petri Dish source, including live editor overrides.
            shared.scenes = List.of(segment);
            return List.of(dish, shared);
        }
        return List.of(dish);
    }
}
