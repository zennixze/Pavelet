package com.pavelet.compat;

import com.pavelet.client.gui.PaveletPresetScreen;
import com.pavelet.compat.modmenu.PaveletModMenuImpl;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletModMenuImplTest {

    @Test
    @DisplayName("PaveletModMenuImpl implements ModMenuApi")
    void testModMenuApiImplementation() {
        PaveletModMenuImpl impl = new PaveletModMenuImpl();
        assertThat(impl).isInstanceOf(ModMenuApi.class);
    }

    @Test
    @DisplayName("PaveletModMenuImpl returns non-null config screen factory")
    void testModConfigScreenFactoryNonNull() {
        PaveletModMenuImpl impl = new PaveletModMenuImpl();
        ConfigScreenFactory<?> factory = impl.getModConfigScreenFactory();
        assertThat(factory).isNotNull();
    }
}
