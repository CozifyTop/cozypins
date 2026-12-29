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
    private static Object transferMenuRef;
    private static final java.util.Map<String, Boolean> TRANSFER_CACHE = new java.util.HashMap<>();

    private CozyPinsRuntime() {
    }

    static void set(IJeiRuntime r) {
        runtime = r;
    }

    static void clear() {
        CATEGORIES.clear();
        TRANSFER_CACHE.clear();
        transferMenuRef = null;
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

    private static class TransferTarget {
        @SuppressWarnings("rawtypes") mezz.jei.api.recipe.transfer.IRecipeTransferHandler handler;
        Object recipe;
        @SuppressWarnings("rawtypes") mezz.jei.api.recipe.category.IRecipeCategory category;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static TransferTarget findTarget(com.eastrane.cozypins.pin.PinnedRecipe pin,
                                             net.minecraft.world.inventory.AbstractContainerMenu menu) {
        if (runtime == null || pin.recipeId == null || pin.categoryUid == null) return null;
        try {
            var category = categoryFor(pin.categoryUid);
            if (category == null) return null;
            var handler = runtime.getRecipeTransferManager().getRecipeTransferHandler(menu, category).orElse(null);
            if (handler == null) return null;
            var rl = new net.minecraft.resources.ResourceLocation(pin.recipeId);
            Object recipe = runtime.getRecipeManager().createRecipeLookup(category.getRecipeType())
                    .includeHidden().get()
                    .filter(r -> r instanceof net.minecraft.world.item.crafting.Recipe rec && rec.getId().equals(rl))
                    .findFirst().orElse(null);
            if (recipe == null) return null;
            var t = new TransferTarget();
            t.handler = handler;
            t.recipe = recipe;
            t.category = category;
            return t;
        } catch (Exception ignored) {
            return null;
        }
    }

    /** True when JEI can transfer this pin's recipe into the given menu right now. Cached per menu. */
    public static boolean canTransfer(com.eastrane.cozypins.pin.PinnedRecipe pin,
                                      net.minecraft.world.inventory.AbstractContainerMenu menu) {
        if (runtime == null || menu == null || pin.recipeId == null) return false;
        if (menu != transferMenuRef) {
            transferMenuRef = menu;
            TRANSFER_CACHE.clear();
        }
        String key = pin.categoryUid + "|" + pin.recipeId;
        Boolean cached = TRANSFER_CACHE.get(key);
        if (cached != null) return cached;
        boolean ok = findTarget(pin, menu) != null;
        TRANSFER_CACHE.put(key, ok);
        return ok;
    }

    /** JEI's own autofill: asks the transfer handler to move ingredients from the player inventory. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean doTransfer(com.eastrane.cozypins.pin.PinnedRecipe pin,
                                     net.minecraft.world.inventory.AbstractContainerMenu menu,
                                     net.minecraft.world.entity.player.Player player,
                                     boolean maxTransfer) {
        var target = findTarget(pin, menu);
        if (target == null || player == null) return false;
        try {
            IFocus<ItemStack> focus = null;
            outer:
            for (boolean outputsFirst : new boolean[]{true, false}) {
                for (var slot : outputsFirst ? pin.outputs : pin.inputs) {
                    if (slot.stack != null && !slot.stack.isEmpty()) {
                        focus = runtime.getJeiHelpers().getFocusFactory()
                                .createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, slot.stack.copy());
                        break outer;
                    }
                }
            }
            var layout = runtime.getRecipeManager().createRecipeLayoutDrawable(target.category, target.recipe, focus);
            if (layout == null) return false;
            var error = target.handler.transferRecipe(menu, target.recipe, layout.getRecipeSlotsView(), player, maxTransfer, true);
            if (error != null) {
                return false;
            }
            return true;
        } catch (Exception e) {
            com.eastrane.cozypins.CozyPins.LOGGER.debug("CozyPins transfer failed", e);
            return false;
        }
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
