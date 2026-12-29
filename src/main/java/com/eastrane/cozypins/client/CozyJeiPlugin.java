package com.eastrane.cozypins.client;

import com.eastrane.cozypins.CozyPins;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;

@JeiPlugin
public class CozyJeiPlugin implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return new ResourceLocation(CozyPins.MOD_ID, "main");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        CozyPinsRuntime.set(jeiRuntime);
    }

    @Override
    public void onRuntimeUnavailable() {
        CozyPinsRuntime.clear();
    }
}
