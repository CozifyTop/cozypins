package com.eastrane.cozypins.pin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class PinnedRecipe {
    public String title;
    public String categoryUid;
    public int x;
    public int y;
    public final List<Slot> inputs = new ArrayList<>();
    public final List<Slot> outputs = new ArrayList<>();

    /** One captured JEI slot: the stack plus its position relative to its group. */
    public static class Slot {
        public ItemStack stack;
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
        for (Slot s : inputs) sb.append(s.stack.getItem()).append("@").append(s.x).append(',').append(s.y).append(';');
        sb.append('|');
        for (Slot s : outputs) sb.append(s.stack.getItem()).append('x').append(s.stack.getCount()).append("@").append(s.x).append(',').append(s.y).append(';');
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
