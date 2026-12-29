package com.eastrane.cozypins.client;

import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.ItemStack;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.RecipeIngredientRole;

import javax.annotation.Nullable;

public final class CozyPinsRuntime {
    private static IJeiRuntime runtime;
    private static IFocus<ItemStack> showFocus;
    private static IFocus<ItemStack> usesFocus;
    private static final java.util.Map<String, mezz.jei.api.recipe.category.IRecipeCategory<?>> CATEGORIES = new java.util.HashMap<>();

    private CozyPinsRuntime() {
    }

    static void set(IJeiRuntime r) {
        runtime = r;
    }

    static void clear() {
        CATEGORIES.clear();
        runtime = null;
        showFocus = null;
        usesFocus = null;
    }

    @Nullable
    public static IJeiRuntime get() {
        return runtime;
    }

    public static void showRecipes(ItemStack stack) {
        if (runtime == null) return;
        IFocus<ItemStack> focus = runtime.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, stack.copy());
        runtime.getRecipesGui().show(focus);
    }

    public static void showUses(ItemStack stack) {
        if (runtime == null) return;
        IFocus<ItemStack> focus = runtime.getJeiHelpers().getFocusFactory()
                .createFocus(RecipeIngredientRole.INPUT, VanillaTypes.ITEM_STACK, stack.copy());
        runtime.getRecipesGui().show(focus);
    }

    /** Resolves (and caches) a JEI recipe category by its type uid, or null. */
    @Nullable
    public static mezz.jei.api.recipe.category.IRecipeCategory<?> categoryFor(String uid) {
        if (runtime == null || uid == null) return null;
        if (CATEGORIES.containsKey(uid)) return CATEGORIES.get(uid);
        mezz.jei.api.recipe.category.IRecipeCategory<?> category = null;
        try {
            var type = runtime.getRecipeManager().getRecipeType(new net.minecraft.resources.ResourceLocation(uid));
            if (type.isPresent()) {
                category = runtime.getRecipeManager().createRecipeCategoryLookup()
                        .limitTypes(java.util.List.of(type.get()))
                        .includeHidden().get().findFirst().orElse(null);
            }
        } catch (Exception ignored) {
        }
        CATEGORIES.put(uid, category);
        return category;
    }

    public static boolean matchesShowRecipe(int keyCode, int scanCode) {
        return runtime != null && runtime.getKeyMappings().getShowRecipe()
                .isActiveAndMatches(com.mojang.blaze3d.platform.InputConstants.getKey(keyCode, scanCode));
    }

    public static boolean matchesShowUses(int keyCode, int scanCode) {
        return runtime != null && runtime.getKeyMappings().getShowUses()
                .isActiveAndMatches(com.mojang.blaze3d.platform.InputConstants.getKey(keyCode, scanCode));
    }
}
