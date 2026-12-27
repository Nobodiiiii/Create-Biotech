package com.nobodiiiii.createbiotech.compat.jei;

import com.nobodiiiii.createbiotech.entity.trait.BionicTraitRegistry;
import java.util.List;
import java.util.Objects;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.client.BionicTraitDonorIndex;
import com.nobodiiiii.createbiotech.client.CBItemSearchAliases;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ComputerScratchScreen;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintTableScreen;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.creeperblastchamber.CreeperBlastChamberHighPressureRecipe;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.EndermanStockKeeperRequestMenu;
import com.nobodiiiii.createbiotech.content.sonicdogcannon.SonicDogCannonUpgradeRecipe;
import com.nobodiiiii.createbiotech.content.surgery.BionicDonorPreviewItem;
import com.nobodiiiii.createbiotech.content.wirelessterminal.WirelessStockKeeperRequestMenu;
import com.nobodiiiii.createbiotech.entity.trait.BionicTrait;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBCreativeModeTabs;
import com.nobodiiiii.createbiotech.registry.CBFluids;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.nobodiiiii.createbiotech.registry.CBMenuTypes;
import com.nobodiiiii.createbiotech.registry.CBRecipeTypes;
import com.simibubi.create.Create;
import com.simibubi.create.compat.jei.StockKeeperTransferHandler;
import com.simibubi.create.content.kinetics.crusher.AbstractCrushingRecipe;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.vanilla.IJeiAnvilRecipe;
import mezz.jei.api.registration.IAdvancedRegistration;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IIngredientAliasRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IModIngredientRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

@JeiPlugin
public class CreateBiotechJeiPlugin implements IModPlugin {
	private static IJeiRuntime traitRuntime;
	private static boolean catalogListenerRegistered;
	private static List<BionicTrait> registeredTraits = List.of();

	static IJeiRuntime traitRuntime() {
		return Objects.requireNonNull(traitRuntime, "JEI runtime is not available");
	}

	private static void refreshTraitIngredients() {
		if (traitRuntime == null) return;
		var manager = traitRuntime.getIngredientManager();
		if (!registeredTraits.isEmpty()) manager.removeIngredientsAtRuntime(BionicTraitJeiIngredient.TYPE, registeredTraits);
		registeredTraits = BionicTraitRegistry.clientTraits();
		if (!registeredTraits.isEmpty()) manager.addIngredientsAtRuntime(BionicTraitJeiIngredient.TYPE, registeredTraits);
	}

	private static final RecipeType<AbstractCrushingRecipe> CREATE_CRUSHING =
		new RecipeType<>(Create.asResource("crushing"), AbstractCrushingRecipe.class);

	@Override
	public ResourceLocation getPluginUid() {
		return CreateBiotech.asResource("jei_plugin");
	}

	@Override
	public void registerIngredientAliases(IIngredientAliasRegistration registration) {
		CBItemSearchAliases.forEach(registration::addAlias);
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		traitRuntime = runtime;
		registeredTraits = List.copyOf(runtime.getIngredientManager().getAllIngredients(BionicTraitJeiIngredient.TYPE));
		if (!catalogListenerRegistered) {
			BionicTraitRegistry.addClientCatalogListener(CreateBiotechJeiPlugin::refreshTraitIngredients);
			catalogListenerRegistered = true;
		}
		refreshTraitIngredients();
		BionicTraitDonorIndex.setJeiRuntimeAvailable(true);
		// Keep internal and command-only items hidden even with JEI's showHiddenIngredients enabled.
		var manager = runtime.getIngredientManager();
		List<ItemStack> hiddenItems = manager.getAllIngredients(VanillaTypes.ITEM_STACK).stream()
			.filter(stack -> stack.is(CBItems.MIMIC_DEBUG_STICK.get())
				|| stack.is(CBItems.SURGERY_GUIDE.get())
				|| stack.is(CBItems.ENDERMAN_STOCK_KEEPER.get())
				|| stack.is(CBItems.BORROWED_SURGICAL_TOOL.get())
				|| stack.is(CBItems.BORROWED_CREATIVE_SURGICAL_TOOL.get())
				|| stack.is(CBItems.SLIME_CULTURE_CHAMBER.get())
				|| stack.is(CBItems.HONEYCOMB_GAUGE_CLUSTER.get())).toList();
		if (!hiddenItems.isEmpty())
			manager.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, hiddenItems);
	}

	@Override
	public void onRuntimeUnavailable() {
		traitRuntime = null; registeredTraits = List.of();
		BionicTraitDonorIndex.setJeiRuntimeAvailable(false);
	}

	@Override
	public void registerAdvanced(IAdvancedRegistration registration) {
		registration.addTypedRecipeManagerPlugin(BionicTraitJeiCategory.TYPE, new BionicTraitRecipeManagerPlugin());
	}

	@Override
	public void registerGuiHandlers(IGuiHandlerRegistration registration) {
		registration.addGuiContainerHandler(GreenprintTableScreen.class, new IGuiContainerHandler<GreenprintTableScreen>() {
			@Override
			public List<Rect2i> getGuiExtraAreas(GreenprintTableScreen screen) {
				return screen.getExtraAreas();
			}
		});
		registration.addGhostIngredientHandler(ComputerScratchScreen.class, new ComputerGhostIngredientHandler());
		registration.addGuiContainerHandler(ComputerScratchScreen.class, new IGuiContainerHandler<ComputerScratchScreen>() {
			@Override
			public List<Rect2i> getGuiExtraAreas(ComputerScratchScreen screen) {
				return screen.getExtraAreas();
			}
		});
	}

	@Override
	public void registerItemSubtypes(ISubtypeRegistration registration) {
		registration.registerSubtypeInterpreter(CBItems.BIONIC_DONOR_PREVIEW.get(), new ISubtypeInterpreter<ItemStack>() {
			@Override
			public Object getSubtypeData(ItemStack stack, UidContext context) {
				return BionicDonorPreviewItem.entityId(stack);
			}

			@Override
			@SuppressWarnings("deprecation") // JEI 19 still requires this legacy UID compatibility method.
			public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
				ResourceLocation id = BionicDonorPreviewItem.entityId(stack);
				return id == null ? "" : id.toString();
			}
		});
	}

	@Override
	public void registerIngredients(IModIngredientRegistration registration) {
		registration.register(BionicTraitJeiIngredient.TYPE, BionicTraitRegistry.clientTraits(),
			new BionicTraitJeiIngredient(), new BionicTraitJeiIngredient.Renderer(), BionicTraitJeiIngredient.CODEC);
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		var gui = registration.getJeiHelpers().getGuiHelper();
		// Keep using EMI's JEI bridge for all categories, including the searchable trait entries.
		registration.addRecipeCategories(ModList.get().isLoaded("emi")
			? new BionicTraitJemiCategory(gui) : new BionicTraitJeiCategory(gui));
		registration.addRecipeCategories(new SlimeTransformationJeiCategory());
		registration.addRecipeCategories(new BiologicalItemApplicationJeiCategory());
		registration.addRecipeCategories(new CreeperBlastChamberHighPressureJeiCategory());
		registration.addRecipeCategories(new SquidPrinterJeiCategory());
		registration.addRecipeCategories(new EvokerEnchantingChamberJeiCategory());
	}

	@Override
	public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
		registration.getSmithingCategory()
			.addExtension(SonicDogCannonUpgradeRecipe.class, new SonicDogCannonUpgradeJeiExtension());
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		// Trait pages are supplied by the dynamic recipe-manager plugin.
		registration.addIngredientInfo(
			new FluidStack(CBFluids.TELEPORTATION.get(), FluidType.BUCKET_VOLUME),
			NeoForgeTypes.FLUID_STACK,
			Component.translatable("create_biotech.jei.teleportation.info"));
		registration.addRecipes(SlimeTransformationJeiCategory.TYPE, List.of(
			SlimeTransformationJeiRecipe.beltToSlimeBelt(),
			SlimeTransformationJeiRecipe.beltToMagmaBelt()));
		registration.addRecipes(BiologicalItemApplicationJeiCategory.TYPE,
			BiologicalItemApplicationJeiRecipe.createRecipes());
		registration.addRecipes(CreeperBlastChamberHighPressureJeiCategory.TYPE,
			creeperBlastChamberHighPressureRecipes());
		registration.addRecipes(SquidPrinterJeiCategory.TYPE, SquidPrinterJeiRecipes.create());
		registration.addRecipes(EvokerEnchantingChamberJeiCategory.TYPE, EvokerEnchantingChamberJeiRecipes.create());
		registration.addRecipes(RecipeTypes.ANVIL, cardboardBoxNamingRecipes(registration));
	}

	@Override
	public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
		registration.addRecipeCatalyst(CBBlocks.SURGICAL_TABLE.get(), BionicTraitJeiCategory.TYPE);
		registration.addRecipeCatalyst(CBBlocks.CREEPER_BLAST_CHAMBER.get(), CREATE_CRUSHING);
		registration.addRecipeCatalyst(CBBlocks.CREEPER_BLAST_CHAMBER.get(),
			CreeperBlastChamberHighPressureJeiCategory.TYPE);
		registration.addRecipeCatalyst(new ItemStack(CBBlocks.SQUID_PRINTER.get()), SquidPrinterJeiCategory.TYPE);
		registration.addRecipeCatalyst(new ItemStack(CBBlocks.EVOKER_ENCHANTING_CHAMBER.get()),
			EvokerEnchantingChamberJeiCategory.TYPE);
	}

	@Override
	public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
		registration.addUniversalRecipeTransferHandler(new HoneycombGaugeRecipeTransferHandler(
			registration.getTransferHelper()));
		StockKeeperTransferHandler delegate = new StockKeeperTransferHandler(registration.getJeiHelpers());
		registration.addUniversalRecipeTransferHandler(new StockKeeperTransferHandlerAdapter<>(
			EndermanStockKeeperRequestMenu.class, CBMenuTypes.ENDERMAN_STOCK_KEEPER_REQUEST.get(), delegate));
		registration.addUniversalRecipeTransferHandler(new StockKeeperTransferHandlerAdapter<>(
			WirelessStockKeeperRequestMenu.class, CBMenuTypes.WIRELESS_STOCK_KEEPER_REQUEST.get(), delegate));
	}

	private static List<RecipeHolder<CreeperBlastChamberHighPressureRecipe>> creeperBlastChamberHighPressureRecipes() {
		ClientPacketListener connection = Minecraft.getInstance()
			.getConnection();
		if (connection == null)
			return List.of();

		return connection.getRecipeManager()
			.getAllRecipesFor(CBRecipeTypes.CREEPER_BLAST_CHAMBER_HIGH_PRESSURE_TYPE.get());
	}

	private static List<IJeiAnvilRecipe> cardboardBoxNamingRecipes(IRecipeRegistration registration) {
		Level level = Minecraft.getInstance().level;
		if (level == null)
			return List.of();

		List<ItemStack> largeInputs = CBCreativeModeTabs.LARGE_CARDBOARD_BOXES.get()
			.getDisplayItems()
			.stream()
			.filter(CapturedEntityBoxHelper::hasCapturedEntity)
			.map(stack -> stack.copyWithCount(1))
			.toList();
		List<ItemStack> smallInputs = CBConfigs.SERVER.cardboardBox.smallBoxEntityAllowlist.get()
			.stream()
			.map(ResourceLocation::tryParse)
			.filter(Objects::nonNull)
			.distinct()
			.map(BuiltInRegistries.ENTITY_TYPE::getOptional)
			.flatMap(optional -> optional.stream())
			.map(entityType -> CapturedEntityBoxHelper.createFilledBox(CBItems.CARDBOARD_BOX.get(), entityType))
			.toList();

		Component exampleName = Component.translatable("create_biotech.jei.cardboard_box.naming.name");
		ItemStack nameTag = new ItemStack(Items.NAME_TAG);
		nameTag.set(DataComponents.CUSTOM_NAME, exampleName);

		IJeiAnvilRecipe smallRecipe = createCardboardBoxNamingRecipe(registration, level,
			smallInputs, nameTag, exampleName, "small_cardboard_box_naming");
		IJeiAnvilRecipe largeRecipe = createCardboardBoxNamingRecipe(registration, level,
			largeInputs, nameTag, exampleName, "cardboard_box_naming");
		if (smallRecipe == null)
			return largeRecipe == null ? List.of() : List.of(largeRecipe);
		return largeRecipe == null ? List.of(smallRecipe) : List.of(smallRecipe, largeRecipe);
	}

	private static IJeiAnvilRecipe createCardboardBoxNamingRecipe(IRecipeRegistration registration, Level level,
		List<ItemStack> inputs, ItemStack nameTag, Component exampleName, String recipeId) {
		if (inputs.isEmpty())
			return null;

		List<ItemStack> outputs = inputs.stream()
			.map(input -> {
				ItemStack output = input.copy();
				CapturedEntityBoxHelper.applyNameToCapturedEntity(output, level.registryAccess(), exampleName);
				return output;
			})
			.toList();

		return registration.getVanillaRecipeFactory()
			.createAnvilRecipe(inputs, List.of(nameTag), outputs,
				CreateBiotech.asResource(recipeId));
	}
}
