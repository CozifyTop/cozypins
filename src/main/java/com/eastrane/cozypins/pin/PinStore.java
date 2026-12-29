package com.eastrane.cozypins.pin;

import com.eastrane.cozypins.CozyPins;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.Registry;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class PinStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<PinnedRecipe> PINS = new ArrayList<>();
    private static boolean loaded;

    private PinStore() {
    }

    private static Path file() {
        return FMLPaths.GAMEDIR.get().resolve("config/cozypins/pins.json");
    }

    public static List<PinnedRecipe> pins() {
        if (!loaded) load();
        return PINS;
    }

    public static void load() {
        loaded = true;
        PINS.clear();
        Path f = file();
        if (!Files.exists(f)) return;
        try {
            JsonElement root = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), JsonElement.class);
            if (root == null || !root.isJsonArray()) return;
            for (JsonElement el : root.getAsJsonArray()) {
                JsonObject o = el.getAsJsonObject();
                PinnedRecipe pin = new PinnedRecipe(
                        o.has("title") ? o.get("title").getAsString() : "Recipe",
                        o.has("x") ? o.get("x").getAsInt() : 8,
                        o.has("y") ? o.get("y").getAsInt() : 8);
                if (o.has("category") && !o.get("category").isJsonNull()) {
                    pin.categoryUid = o.get("category").getAsString();
                }
                if (o.has("scale") && !o.get("scale").isJsonNull()) {
                    pin.scale = Math.max(0.4f, Math.min(3.0f, o.get("scale").getAsFloat()));
                }
                if (o.has("recipeId") && !o.get("recipeId").isJsonNull()) {
                    pin.recipeId = o.get("recipeId").getAsString();
                }
                readSlots(o, "inputs", pin.inputs);
                readSlots(o, "outputs", pin.outputs);
                PINS.add(pin);
            }
        } catch (Exception e) {
            CozyPins.LOGGER.warn("Failed to load cozy pins", e);
        }
    }

    public static void save() {
        try {
            JsonArray arr = new JsonArray();
            for (PinnedRecipe pin : PINS) {
                JsonObject o = new JsonObject();
                o.addProperty("title", pin.title);
                o.addProperty("x", pin.x);
                o.addProperty("y", pin.y);
                if (pin.categoryUid != null) o.addProperty("category", pin.categoryUid);
                if (Math.abs(pin.scale - 1.0f) > 0.001f) o.addProperty("scale", Math.round(pin.scale * 100f) / 100f);
                if (pin.recipeId != null) o.addProperty("recipeId", pin.recipeId);
                o.add("inputs", writeSlots(pin.inputs));
                o.add("outputs", writeSlots(pin.outputs));
                arr.add(o);
            }
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, GSON.toJson(arr), StandardCharsets.UTF_8);
        } catch (IOException e) {
            CozyPins.LOGGER.warn("Failed to save cozy pins", e);
        }
    }

    private static void readSlots(JsonObject o, String key, List<PinnedRecipe.Slot> out) {
        if (!o.has(key) || !o.get(key).isJsonArray()) return;
        int i = 0;
        for (JsonElement el : o.getAsJsonArray(key)) {
            JsonObject s = el.getAsJsonObject();
            if (s.has("fluid") && s.get("fluid").isJsonObject()) {
                JsonObject fo = s.getAsJsonObject("fluid");
                try {
                    ResourceLocation frl = new ResourceLocation(fo.get("id").getAsString());
                    Fluid fluid = Registry.FLUID.get(frl);
                    if (fluid != null) {
                        int amount = fo.has("amount") ? Math.max(1, fo.get("amount").getAsInt()) : 1000;
                        int sx = s.has("x") ? s.get("x").getAsInt() : (i % 3) * 18;
                        int sy = s.has("y") ? s.get("y").getAsInt() : (i / 3) * 18;
                        PinnedRecipe.Slot slot = new PinnedRecipe.Slot(new FluidStack(fluid, amount), sx, sy);
                        readTooltip(s, slot);
                        out.add(slot);
                    }
                } catch (Exception ignored) {
                }
                i++;
                continue;
            }
            String id = s.get("id").getAsString();
            net.minecraft.resources.ResourceLocation rl;
            try {
                rl = new net.minecraft.resources.ResourceLocation(id);
            } catch (Exception e) {
                i++;
                continue;
            }
            Item item = Registry.ITEM.get(rl);
            if (item == null) {
                i++;
                continue;
            }
            int count = s.has("count") ? s.get("count").getAsInt() : 1;
            ItemStack stack = new ItemStack(item, Math.max(1, count));
            if (s.has("tag") && !s.get("tag").isJsonNull()) {
                try {
                    stack.setTag(TagParser.parseTag(s.get("tag").getAsString()));
                } catch (Exception ignored) {
                }
            }
            // v2 entries carry slot positions; v1 pins get a synthesized 3-wide grid
            int sx = s.has("x") ? s.get("x").getAsInt() : (i % 3) * 18;
            int sy = s.has("y") ? s.get("y").getAsInt() : (i / 3) * 18;
            PinnedRecipe.Slot slot = new PinnedRecipe.Slot(stack, sx, sy);
            readTooltip(s, slot);
            out.add(slot);
            i++;
        }
    }

    private static void readTooltip(JsonObject s, PinnedRecipe.Slot slot) {
        if (s.has("tooltip") && s.get("tooltip").isJsonArray()) {
            List<net.minecraft.network.chat.Component> lines = new ArrayList<>();
            for (JsonElement lineEl : s.getAsJsonArray("tooltip")) {
                try {
                    var comp = net.minecraft.network.chat.Component.Serializer.fromJson(lineEl);
                    if (comp != null) lines.add(comp);
                } catch (Exception ignored) {
                }
            }
            if (!lines.isEmpty()) slot.tooltip = lines;
        }
    }

    private static JsonArray writeSlots(List<PinnedRecipe.Slot> slots) {
        JsonArray arr = new JsonArray();
        for (PinnedRecipe.Slot slot : slots) {
            JsonObject o = new JsonObject();
            if (slot.isFluid()) {
                JsonObject fo = new JsonObject();
                fo.addProperty("id", Registry.FLUID.getKey(slot.fluid.getFluid()).toString());
                fo.addProperty("amount", slot.fluid.getAmount());
                o.add("fluid", fo);
            } else {
                o.addProperty("id", Registry.ITEM.getKey(slot.stack.getItem()).toString());
                o.addProperty("count", slot.stack.getCount());
                o.addProperty("tag", slot.stack.hasTag() ? slot.stack.getTag().toString() : null);
            }
            o.addProperty("x", slot.x);
            o.addProperty("y", slot.y);
            if (slot.tooltip != null && !slot.tooltip.isEmpty()) {
                JsonArray lines = new JsonArray();
                for (var comp : slot.tooltip) {
                    try {
                        lines.add(net.minecraft.network.chat.Component.Serializer.toJsonTree(comp));
                    } catch (Exception ignored) {
                    }
                }
                if (!lines.isEmpty()) o.add("tooltip", lines);
            }
            arr.add(o);
        }
        return arr;
    }
}
