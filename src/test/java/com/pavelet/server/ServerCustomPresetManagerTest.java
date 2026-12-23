package com.pavelet.server;

import com.pavelet.config.PaveletConfig;
import com.pavelet.data.preset.PaletteEntry;
import com.pavelet.data.preset.PathPreset;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.data.preset.PlacementZone;
import com.pavelet.server.session.ServerCustomPresetManager;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ServerCustomPresetManagerTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        PaveletConfig cfg = new PaveletConfig();
        PaveletConfig.setInstance(cfg);
        ServerCustomPresetManager.clearAll();
    }

    @AfterEach
    void tearDown() {
        ServerCustomPresetManager.clearAll();
        PathPresetManager.init();
        PaveletConfig.setInstance(new PaveletConfig());
    }

    private static PathPreset makePreset(String path, String name, String block) {
        return new PathPreset(
                Identifier.fromNamespaceAndPath("pavelet", path),
                1,
                name,
                "preset.pavelet." + path,
                10L,
                3,
                0.15,
                0.35,
                "#pavelet:natural_terrains",
                Identifier.fromNamespaceAndPath("minecraft", "dirt"),
                true,
                true,
                List.of(new PaletteEntry(Identifier.fromNamespaceAndPath("minecraft", block), 100.0, PlacementZone.ANY))
        );
    }

    @Test
    @DisplayName("mergeServerAndLocalPresets keeps server presets authoritative, isolates personal presets, and handles collisions")
    void testMergeServerAndLocalPresets() {
        PathPreset serverDefault = makePreset("rustic_dirt_path", "Server Rustic", "dirt_path");
        PathPreset serverCustom = makePreset("medieval_road", "Server Medieval", "cobblestone");
        PathPreset localOverrideDefault = makePreset("rustic_dirt_path", "Local Rustic Override", "stone");
        PathPreset localColliding = makePreset("medieval_road", "Local Colliding", "sand");
        PathPreset localPersonal = makePreset("my_spruce_road", "My Spruce Road", "stone_bricks");

        PathPresetManager.mergeServerAndLocalPresets(
                List.of(serverDefault, serverCustom),
                List.of(localOverrideDefault, localColliding, localPersonal)
        );

        // Server presets live in PRESETS and win on ID collision
        assertThat(PathPresetManager.isRemoteMergedMode()).isTrue();
        assertThat(PathPresetManager.isServerPreset(serverDefault.id())).isTrue();
        assertThat(PathPresetManager.isServerPreset(serverCustom.id())).isTrue();
        assertThat(PathPresetManager.getClientPreset(serverDefault.id()).name()).isEqualTo("Server Rustic");
        assertThat(PathPresetManager.getClientPreset(serverCustom.id()).name()).isEqualTo("Server Medieval");

        // Personal preset is isolated in PERSONAL_PRESETS (never pollutes server-side hasPreset())
        assertThat(PathPresetManager.hasPreset(localPersonal.id())).isFalse();
        assertThat(PathPresetManager.hasClientPreset(localPersonal.id())).isTrue();
        assertThat(PathPresetManager.isPersonalLocalPreset(localPersonal.id())).isTrue();
        assertThat(PathPresetManager.isServerPreset(localPersonal.id())).isFalse();
        assertThat(PathPresetManager.getClientPreset(localPersonal.id()).name()).isEqualTo("My Spruce Road");

        // Available list filtering honors includePersonal flag
        assertThat(PathPresetManager.getAvailablePresetIds(true))
                .containsExactlyInAnyOrder(serverDefault.id(), serverCustom.id(), localPersonal.id());
        assertThat(PathPresetManager.getAvailablePresetIds(false))
                .containsExactlyInAnyOrder(serverDefault.id(), serverCustom.id());

        // Server presets cannot be overwritten or deleted as personal presets
        assertThat(PathPresetManager.isDeletableCustomPreset(serverCustom.id())).isFalse();
        assertThat(PathPresetManager.isDeletableCustomPreset(localPersonal.id())).isTrue();
        assertThat(PathPresetManager.savePersonalPresetToConfig(localColliding)).isFalse();
    }

    @Test
    @DisplayName("ServerCustomPresetManager resolves server presets first and enforces allowCustomPlayerPresets")
    void testResolvePresetAndConfigToggle() {
        PathPreset serverPreset = makePreset("rustic_dirt_path", "Server Rustic", "dirt_path");
        PathPresetManager.replaceAllPresets(List.of(serverPreset));

        // Server preset always resolves as non-personal
        var resolvedServer = ServerCustomPresetManager.resolvePreset(null, serverPreset.id());
        assertThat(resolvedServer.missingOrDisallowed()).isFalse();
        assertThat(resolvedServer.isPersonal()).isFalse();
        assertThat(resolvedServer.preset().id()).isEqualTo(serverPreset.id());

        // Unknown preset without registered personal preset returns missingOrDisallowed
        Identifier unknownId = Identifier.fromNamespaceAndPath("pavelet", "missing_personal");
        var resolvedMissing = ServerCustomPresetManager.resolvePreset(null, unknownId);
        assertThat(resolvedMissing.missingOrDisallowed()).isTrue();
        assertThat(resolvedMissing.preset()).isNull();

        // Config toggle flips isPlayerAllowedCustomPresets cleanly
        assertThat(ServerCustomPresetManager.isPlayerAllowedCustomPresets(null)).isTrue();
        PaveletConfig.getInstance().allowCustomPlayerPresets = false;
        assertThat(ServerCustomPresetManager.isPlayerAllowedCustomPresets(null)).isFalse();
    }

    @Test
    @DisplayName("PathBuildTask tracks personalPreset flag accurately for mid-build server revocation")
    void testPathBuildTaskPersonalPresetFlag() {
        var personalTask = new com.pavelet.core.generator.PathBuildTask(
                java.util.UUID.randomUUID(),
                List.of(),
                java.util.Map.of(),
                java.util.Map.of(),
                false,
                com.pavelet.core.generator.PathBuildTask.BuildMode.PROXIMITY,
                null,
                makePreset("my_road", "My Road", "cobblestone"),
                null,
                false
        );
        var serverTask = new com.pavelet.core.generator.PathBuildTask(
                java.util.UUID.randomUUID(),
                List.of(),
                java.util.Map.of(),
                java.util.Map.of(),
                false,
                com.pavelet.core.generator.PathBuildTask.BuildMode.PROXIMITY,
                null,
                makePreset("rustic_dirt_path", "Rustic", "dirt_path"),
                null,
                true
        );

        assertThat(personalTask.isPersonalPreset()).isTrue();
        assertThat(serverTask.isPersonalPreset()).isFalse();
    }
}
