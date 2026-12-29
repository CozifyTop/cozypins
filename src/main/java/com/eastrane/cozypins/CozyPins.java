package com.eastrane.cozypins;

import com.eastrane.cozypins.client.PinOverlay;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(CozyPins.MOD_ID)
public class CozyPins {
    public static final String MOD_ID = "cozypins";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    public CozyPins() {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            MinecraftForge.EVENT_BUS.register(new PinOverlay());
        }
    }
}
