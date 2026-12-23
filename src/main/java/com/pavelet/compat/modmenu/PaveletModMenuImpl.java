package com.pavelet.compat.modmenu;

import com.pavelet.client.gui.PaveletPresetScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * Mod Menu entrypoint implementation for Pavelet.
 * Provides direct factory instantiation of the 100% native vanilla PaveletPresetScreen.
 */
public class PaveletModMenuImpl implements ModMenuApi {

    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return PaveletPresetScreen::new;
    }
}
