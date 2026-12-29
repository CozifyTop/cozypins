package com.eastrane.cozypins.pin;

import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class PinnedRecipe {
    public String title;
    public String categoryUid;
    /** Vanilla recipe id (e.g. minecraft:oak_planks) for JEI transfer,
     *  or null for recipes JEI exposes without a registry id. */
    public String recipeId;
    public int x;
    public int y;
    /** Per-pin zoom (scroll over the card), 1.0 = native size. */
    public float scale = 1.0f;
    public final List<Slot> inputs = new ArrayList<>();
    public final List<Slot> outputs = new ArrayList<>();

    /** One captured JEI slot: the stack plus its position relative to its group. */
    public static class Slot {
        public ItemStack stack;
        /** Non-null for fluid slots (stack is null then): the fluid and its amount. */
        public FluidStack fluid;
        public int x;
        public int y;
        /** Full tooltip JEI assembled for this slot at capture time (item
         *  lines plus slot extras like chance %), or null for pins captured
         *  before this field existed. */
        public List<Component> tooltip;

        public Slot(ItemStack stack, int x, int y) {
            this.stack = stack;
            this.x = x;
            this.y = y;
        }

        public Slot(FluidStack fluid, int x, int y) {
            this.fluid = fluid;
            this.x = x;
            this.y = y;
        }

        public boolean isFluid() {
            return fluid != null;
        }

        public String key(boolean withCount) {
            if (isFluid()) {
                return "fluid:" + Registry.FLUID.getKey(fluid.getFluid()) + "x" + fluid.getAmount();
            }
            return stack.getItem().toString() + (withCount ? "x" + stack.getCount() : "");
        }
    }

    public PinnedRecipe() {
    }

    public PinnedRecipe(String title, int x, int y) {
        this.title = title;
        this.x = x;
        this.y = y;
    }

    public String signature() {
        StringBuilder sb = new StringBuilder();
        sb.append(title).append('|');
        for (Slot s : inputs) sb.append(s.key(false)).append("@").append(s.x).append(',').append(s.y).append(';');
        sb.append('|');
        for (Slot s : outputs) sb.append(s.key(true)).append("@").append(s.x).append(',').append(s.y).append(';');
        return sb.toString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PinnedRecipe other)) return false;
        return signature().equals(other.signature());
    }

    @Override
    public int hashCode() {
        return Objects.hash(signature());
    }
}
