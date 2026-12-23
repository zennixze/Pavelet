package com.pavelet.client;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.pavelet.client.hud.PaveletHudOverlay;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletHudOverlayTest {

    @Test
    @DisplayName("Mode toggle messages generate correct translatable components")
    void testModeToggleMessages() {
        Component onMsg = PaveletHudOverlay.getModeToggleMessage(true);
        Component offMsg = PaveletHudOverlay.getModeToggleMessage(false);

        assertThat(onMsg.getContents()).isInstanceOf(TranslatableContents.class);
        TranslatableContents onContents = (TranslatableContents) onMsg.getContents();
        assertThat(onContents.getKey()).isEqualTo("pavelet.hud.toggle_on");

        assertThat(offMsg.getContents()).isInstanceOf(TranslatableContents.class);
        TranslatableContents offContents = (TranslatableContents) offMsg.getContents();
        assertThat(offContents.getKey()).isEqualTo("pavelet.hud.toggle_off");
    }

    @Test
    @DisplayName("Preset selected messages generate correct translatable components")
    void testPresetSelectedMessage() {
        Identifier id = Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path");
        Component msg = PaveletHudOverlay.getPresetSelectedMessage(id, "Rustic Dirt Path");

        assertThat(msg.getContents()).isInstanceOf(TranslatableContents.class);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertThat(contents.getKey()).isEqualTo("pavelet.hud.preset_selected");
        assertThat(contents.getArgs()).contains("Rustic Dirt Path");
    }

    @Test
    @DisplayName("Radius changed messages generate correct translatable components")
    void testRadiusChangedMessage() {
        Component msg = PaveletHudOverlay.getRadiusChangedMessage(4);
        assertThat(msg.getContents()).isInstanceOf(TranslatableContents.class);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertThat(contents.getKey()).isEqualTo("pavelet.hud.radius_changed");
        assertThat(contents.getArgs()).contains(4);
    }

    @Test
    @DisplayName("Missing materials messages generate correct translatable components")
    void testMissingMaterialsMessage() {
        Component msg = PaveletHudOverlay.getMissingMaterialsMessage("Cobblestone", 12);
        assertThat(msg.getContents()).isInstanceOf(TranslatableContents.class);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertThat(contents.getKey()).isEqualTo("pavelet.hud.missing_materials");
        assertThat(contents.getArgs()).contains("Cobblestone", 12);
    }

    @Test
    @DisplayName("Waypoint action messages generate correct translatable components")
    void testWaypointActionMessages() {
        BlockPos pos = new BlockPos(10, 64, 20);

        Component addMsg = PaveletHudOverlay.getWaypointAddedMessage(pos, 2);
        assertThat(addMsg.getContents()).isInstanceOf(TranslatableContents.class);
        assertThat(((TranslatableContents) addMsg.getContents()).getKey()).isEqualTo("pavelet.hud.waypoint_added");

        Component undoMsg = PaveletHudOverlay.getWaypointUndoMessage(pos, 1);
        assertThat(undoMsg.getContents()).isInstanceOf(TranslatableContents.class);
        assertThat(((TranslatableContents) undoMsg.getContents()).getKey()).isEqualTo("pavelet.hud.waypoint_undo");

        Component clearMsg = PaveletHudOverlay.getWaypointClearedMessage(3);
        assertThat(clearMsg.getContents()).isInstanceOf(TranslatableContents.class);
        assertThat(((TranslatableContents) clearMsg.getContents()).getKey()).isEqualTo("pavelet.hud.waypoint_cleared");

        Component confirmMsg = PaveletHudOverlay.getWaypointConfirmedMessage(4);
        assertThat(confirmMsg.getContents()).isInstanceOf(TranslatableContents.class);
        assertThat(((TranslatableContents) confirmMsg.getContents()).getKey()).isEqualTo("pavelet.hud.waypoint_confirmed");
    }

    @Test
    @DisplayName("Temporary notification lockout correctly reports active status during duration window")
    void testTemporaryNotificationLockout() {
        PaveletHudOverlay.setNotificationExpiry(5000L);
        assertThat(PaveletHudOverlay.isTemporaryNotificationActive()).isTrue();

        PaveletHudOverlay.setNotificationExpiry(-1000L);
        assertThat(PaveletHudOverlay.isTemporaryNotificationActive()).isFalse();
    }

    @Test
    @DisplayName("Localization files exist and contain all required keys")
    void testLocalizationFiles() throws Exception {
        Gson gson = new Gson();
        JsonObject en = loadLangJson("/assets/pavelet/lang/en_us.json", gson);
        JsonObject id = loadLangJson("/assets/pavelet/lang/id_id.json", gson);

        assertThat(en).isNotNull();
        assertThat(id).isNotNull();

        List<String> requiredKeys = List.of(
                "pavelet.hud.toggle_on",
                "pavelet.hud.toggle_off",
                "pavelet.hud.preset_selected",
                "pavelet.hud.radius_changed",
                "pavelet.hud.missing_materials",
                "pavelet.hud.waypoint_added",
                "pavelet.hud.waypoint_undo",
                "pavelet.hud.waypoint_cleared",
                "pavelet.hud.waypoint_confirmed",
                "key.category.pavelet",
                "key.pavelet.modifier_radius",
                "key.pavelet.cycle_preset_next",
                "key.pavelet.cycle_preset_prev",
                "key.pavelet.radius_increase",
                "key.pavelet.radius_decrease",
                "key.pavelet.toggle_pavelet",
                "key.pavelet.undo_waypoint",
                "key.pavelet.redo_waypoint",
                "key.pavelet.clear_waypoints",
                "pavelet.hud.blueprint_locked",
                "pavelet.hud.blueprint_locked_autopick",
                "pavelet.hud.blueprint_unlocked",
                "pavelet.config.protectCoreZone",
                "pavelet.config.protectCoreZone.desc",
                "pavelet.config.category.materials",
                "preset.pavelet.rustic_dirt_path",
                "preset.pavelet.stone_cobble_road",
                "preset.pavelet.gravel_trail",
                "preset.pavelet.desert_sandstone_path"
        );

        for (String key : requiredKeys) {
            assertThat(en.has(key)).withFailMessage("Missing key '%s' in en_us.json", key).isTrue();
            assertThat(id.has(key)).withFailMessage("Missing key '%s' in id_id.json", key).isTrue();
            assertThat(en.get(key).getAsString()).isNotEmpty();
            assertThat(id.get(key).getAsString()).isNotEmpty();
        }
    }

    @Test
    @DisplayName("isActionBarFeedbackEnabled respects PaveletConfig.showActionBarFeedback and resolvePresetDisplayName falls back safely")
    void testActionBarToggleAndPresetDisplayName() {
        var cfg = com.pavelet.config.PaveletConfig.getInstance();
        boolean prev = cfg.showActionBarFeedback;
        try {
            cfg.showActionBarFeedback = false;
            assertThat(PaveletHudOverlay.isActionBarFeedbackEnabled()).isFalse();
            cfg.showActionBarFeedback = true;
            assertThat(PaveletHudOverlay.isActionBarFeedbackEnabled()).isTrue();
        } finally {
            cfg.showActionBarFeedback = prev;
        }

        Identifier id = Identifier.fromNamespaceAndPath("pavelet", "custom_road");
        assertThat(PaveletHudOverlay.resolvePresetDisplayName(null, id)).isEqualTo("custom_road");
    }

    @Test
    @DisplayName("shouldPlayCompletionChime deduplicates same-tick server confirm chimes within 400ms")
    void testCompletionChimeDeduplicationWindow() {
        long t0 = 100_000L;
        PaveletHudOverlay.recordServerConfirmChime(t0);
        assertThat(PaveletHudOverlay.shouldPlayCompletionChime(t0)).isFalse();
        assertThat(PaveletHudOverlay.shouldPlayCompletionChime(t0 + 50L)).isFalse();
        assertThat(PaveletHudOverlay.shouldPlayCompletionChime(t0 + PaveletHudOverlay.CONFIRM_CHIME_DEDUPE_WINDOW_MS - 1L)).isFalse();
        assertThat(PaveletHudOverlay.shouldPlayCompletionChime(t0 + PaveletHudOverlay.CONFIRM_CHIME_DEDUPE_WINDOW_MS)).isTrue();
        assertThat(PaveletHudOverlay.shouldPlayCompletionChime(t0 + 2_000L)).isTrue();
    }

    private JsonObject loadLangJson(String path, Gson gson) throws Exception {
        try (InputStream stream = getClass().getResourceAsStream(path)) {
            if (stream == null) {
                return null;
            }
            return gson.fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), JsonObject.class);
        }
    }
}
