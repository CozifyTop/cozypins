package com.eastrane.cozypins.pin;

import com.eastrane.cozypins.CozyPins;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads the recipes currently shown in JEI's recipe screen via reflection
 * over JEI's public layout objects (no JEI internals are reproduced).
 * Slot positions come from JEI's public IRecipeSlotDrawable.getRect().
 */
public final class RecipeCapture {
    public static final String JEI_RECIPES_GUI = "mezz.jei.gui.recipes.RecipesGui";

    private RecipeCapture() {
    }

    public static boolean isJeiRecipesScreen(Screen screen) {
        return screen != null && JEI_RECIPES_GUI.equals(screen.getClass().getName());
    }

    public static class CapturedLayout {
        public final IRecipeLayoutDrawable<?> layout;
        public final Rect2i borderRect;

        CapturedLayout(IRecipeLayoutDrawable<?> layout, Rect2i borderRect) {
            this.layout = layout;
            this.borderRect = borderRect;
        }
    }

    /** Raw JEI layout-button list backing the screen, or null. Used as a cache token. */
    public static List<?> layoutsList(Screen screen) {
        try {
            Object layoutsObj = readField(screen, "layouts");
            if (layoutsObj == null) return null;
            Object listObj = readField(layoutsObj, "recipeLayoutsWithButtons");
            return listObj instanceof List<?> list ? list : null;
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static List<CapturedLayout> scan(Screen screen) {
        List<CapturedLayout> out = new ArrayList<>();
        try {
            Object layoutsObj = readField(screen, "layouts");
            if (layoutsObj == null) return out;
            Object listObj = readField(layoutsObj, "recipeLayoutsWithButtons");
            if (!(listObj instanceof List<?> list)) return out;
            for (Object entry : list) {
                Object drawable = invoke(entry, "recipeLayout");
                if (drawable instanceof IRecipeLayoutDrawable<?> layout) {
                    out.add(new CapturedLayout(layout, rectOf(layout)));
                }
            }
        } catch (Exception e) {
            CozyPins.LOGGER.debug("CozyPins capture scan failed", e);
        }
        return out;
    }

    public static PinnedRecipe toPin(CapturedLayout captured, int x, int y) {
        PinnedRecipe pin = new PinnedRecipe("Recipe", x, y);
        try {
            int idxIn = 0;
            int idxOut = 0;
            for (IRecipeSlotView slot : captured.layout.getRecipeSlotsView().getSlotViews()) {
                Optional<ItemStack> displayed = slot.getDisplayedItemStack();
                if (displayed.isEmpty() || displayed.get().isEmpty()) {
                    displayed = slot.getItemStacks().findFirst();
                }
                ItemStack stack = null;
                FluidStack fluid = null;
                if (displayed.isPresent() && !displayed.get().isEmpty()) {
                    stack = displayed.get().copy();
                } else {
                    // Fluid slot: JEI's displayed ingredient wraps a Forge
                    // FluidStack (Create tanks, mixing basins, ...).
                    try {
                        var ing = slot.getDisplayedIngredient();
                        if (ing.isPresent() && ing.get().getIngredient() instanceof FluidStack fs && !fs.isEmpty()) {
                            fluid = fs.copy();
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (stack == null && fluid == null) continue;
                boolean output = slot.getRole() == RecipeIngredientRole.OUTPUT;
                int sx;
                int sy;
                Rect2i rect = slotRect(slot);
                if (rect != null) {
                    sx = rect.getX();
                    sy = rect.getY();
                } else {
                    int idx = output ? idxOut : idxIn;
                    sx = (idx % 3) * 18;
                    sy = (idx / 3) * 18;
                }
                PinnedRecipe.Slot pinSlot = fluid != null
                        ? new PinnedRecipe.Slot(fluid, sx, sy)
                        : new PinnedRecipe.Slot(stack, sx, sy);
                // JEI's own slot tooltip: stack lines plus slot-specific
                // extras (chance %, recipe id under advanced tooltips, ...).
                if (slot instanceof IRecipeSlotDrawable drawable) {
                    try {
                        var tt = drawable.getTooltip();
                        if (tt != null && !tt.isEmpty()) {
                            pinSlot.tooltip = new ArrayList<>(tt);
                        }
                    } catch (Exception ignored) {
                    }
                }
                if (output) {
                    pin.outputs.add(pinSlot);
                    idxOut++;
                } else {
                    pin.inputs.add(pinSlot);
                    idxIn++;
                }
            }
        } catch (Exception e) {
            CozyPins.LOGGER.debug("CozyPins capture toPin failed", e);
        }
        normalize(pin.inputs);
        normalize(pin.outputs);
        for (PinnedRecipe.Slot s : pin.outputs) {
            if (s.stack != null) {
                pin.title = s.stack.getHoverName().getString();
                break;
            }
        }
        try {
            pin.categoryUid = captured.layout.getRecipeCategory().getRecipeType().getUid().toString();
        } catch (Exception ignored) {
        }
        try {
            Object recipe = captured.layout.getRecipe();
            if (recipe instanceof net.minecraft.world.item.crafting.Recipe r) {
                pin.recipeId = r.getId().toString();
            }
        } catch (Exception ignored) {
        }
        return pin;
    }

    private static void normalize(List<PinnedRecipe.Slot> slots) {
        if (slots.isEmpty()) return;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        for (PinnedRecipe.Slot s : slots) {
            minX = Math.min(minX, s.x);
            minY = Math.min(minY, s.y);
        }
        for (PinnedRecipe.Slot s : slots) {
            s.x -= minX;
            s.y -= minY;
        }
    }

    private static Rect2i slotRect(IRecipeSlotView slot) {
        if (slot instanceof IRecipeSlotDrawable drawable) {
            try {
                return drawable.getRect();
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    // getRectWithBorder() exists in newer JEI 11.x; older API only has getRect()
    private static Rect2i rectOf(IRecipeLayoutDrawable<?> layout) {
        try {
            Object r = invoke(layout, "getRectWithBorder");
            if (r instanceof Rect2i rect) return rect;
        } catch (Exception ignored) {
        }
        return layout.getRect();
    }

    private static Object readField(Object target, String name) throws Exception {
        Class<?> clazz = target.getClass();
        while (clazz != null) {
            try {
                Field f = clazz.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        return null;
    }

    private static Object invoke(Object target, String method) throws Exception {
        Method m = target.getClass().getMethod(method);
        m.setAccessible(true);
        return m.invoke(target);
    }
}
