package com.pavelet.util;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.pavelet.client.hud.MaterialCostEstimator;
import com.pavelet.client.hud.PaveletContextualHud;
import com.pavelet.client.hud.PaveletHudOverlay;
import com.pavelet.client.hud.PaveletTooltipHandler;
import com.pavelet.client.session.BlueprintProgressTracker;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.economy.ToolRequirementResolver;
import com.pavelet.server.interaction.ServerFeedbackFormatter;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletMessagesTest {

    private static final Pattern FORMAT_SPECIFIER = Pattern.compile("%(?:\\d+\\$)?[a-zA-Z]");

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap defaultComponents = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 64)
                .build();
        for (Item item : BuiltInRegistries.ITEM) {
            Holder.Reference<Item> holder = item.builtInRegistryHolder();
            if (holder != null && !holder.areComponentsBound()) {
                holder.bindComponents(defaultComponents);
            }
        }
    }

    @Test
    @DisplayName("All generated chat, HUD, help, tooltip, and feedback components serialize cleanly via ComponentSerialization.CODEC")
    void testComponentSerializationRoundTrip() {
        List<Component> tooltipSamples = new ArrayList<>();
        PaveletTooltipHandler.appendBoundToolTooltip(
                new ItemStack(Items.WOODEN_SHOVEL), PlayerPaveletData.DEFAULT.withEnabled(true), "K", tooltipSamples);
        PaveletTooltipHandler.appendBoundToolTooltip(
                new ItemStack(Items.WOODEN_SHOVEL), PlayerPaveletData.DEFAULT.withEnabled(false), null, tooltipSamples);

        List<Component> samples = new ArrayList<>(List.of(
                PaveletMessages.success("pavelet.hud.toggle_on", "Enabled"),
                PaveletMessages.prefixed("pavelet.hud.toggle_off", "Disabled", ChatFormatting.RED),
                PaveletMessages.error("pavelet.cmd.unknown_preset", "Unknown preset ID: %s",
                        Identifier.fromNamespaceAndPath("pavelet", "missing").toString()),
                PaveletMessages.errorLiteral(null),
                PaveletMessages.styled(null, ChatFormatting.GRAY),
                PaveletMessages.warn("pavelet.hud.tool_equipped", "Equipped %s (%s dur remaining)", "Iron Shovel", "250"),
                PaveletMessages.blueprint("pavelet.hud.blueprint_completed", "✔ Blueprint Completed! (%s blocks)",
                        ChatFormatting.GREEN, 42),
                PaveletMessages.buildHelpMessage("K", false, true),
                PaveletMessages.buildHelpMessage("K", false, false),
                PaveletMessages.buildHelpMessage("K", true, true),
                PaveletHudOverlay.getPresetSelectedMessage(Identifier.fromNamespaceAndPath("pavelet", "gravel_trail"), "Gravel Trail"),
                PaveletHudOverlay.getRadiusChangedMessage(3),
                PaveletHudOverlay.getWaypointAddedMessage(new BlockPos(1, 64, 2), 2),
                PaveletHudOverlay.getWaypointUndoMessage(new BlockPos(1, 64, 2), 1),
                PaveletHudOverlay.getWaypointClearedMessage(4),
                PaveletHudOverlay.getWaypointConfirmedMessage(4),
                PaveletContextualHud.formatHudTag(true, true, true),
                PaveletContextualHud.formatProgressBar(12, 24),
                PaveletContextualHud.formatPlottingOnboardingHint(0, false),
                PaveletContextualHud.formatPlottingOnboardingHint(1, true),
                PaveletContextualHud.formatReadyActionHint(false, false, true),
                PaveletContextualHud.formatWaypointSummary(new MaterialCostEstimator.CostSummary(
                        10,
                        Map.of(Items.COBBLESTONE, 10),
                        Map.of(Items.COBBLESTONE, 4),
                        Map.of("shovels", new ToolRequirementResolver.ToolDurabilitySummary("shovels", 10, 2, 1)),
                        false)),
                BlueprintProgressTracker.formatLockedProgress(new BlueprintProgressTracker.ProgressSnapshot(3, 10, false)),
                ServerFeedbackFormatter.createMaterialErrorChat(
                        Map.of(Items.COBBLESTONE, new InventoryValidator.MaterialRequirement(Items.COBBLESTONE, 10, 4))),
                ServerFeedbackFormatter.createPathStartNotification(5),
                ServerFeedbackFormatter.createPreviousTaskWarningChat(),
                ServerFeedbackFormatter.createPreviousTaskCancelledNotification(true)
        ));
        samples.addAll(tooltipSamples);

        for (Component sample : samples) {
            var encoded = ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, sample);
            assertThat(encoded.error())
                    .as("Component failed to serialize: %s", sample)
                    .isEmpty();
            assertThat(sample.getString()).doesNotContain("%d").doesNotContain("§");
        }
    }

    @Test
    @DisplayName("en_us.json and id_id.json share identical keys, placeholder counts, and no section signs, em-dashes, or %d specifiers")
    void testLocalizationParityAndFormattingHygiene() throws Exception {
        Gson gson = new Gson();
        JsonObject en = loadLangJson("/assets/pavelet/lang/en_us.json", gson);
        JsonObject id = loadLangJson("/assets/pavelet/lang/id_id.json", gson);

        assertThat(en).isNotNull();
        assertThat(id).isNotNull();
        assertThat(id.keySet()).containsExactlyInAnyOrderElementsOf(en.keySet());

        for (String key : en.keySet()) {
            String enVal = en.get(key).getAsString();
            String idVal = id.get(key).getAsString();

            assertThat(enVal).as("en_us key '%s'", key).doesNotContain("§").doesNotContain("—").doesNotContain("%d");
            assertThat(idVal).as("id_id key '%s'", key).doesNotContain("§").doesNotContain("—").doesNotContain("%d");
            assertThat(countPlaceholders(idVal))
                    .as("Placeholder count mismatch for key '%s' (en='%s', id='%s')", key, enVal, idVal)
                    .isEqualTo(countPlaceholders(enVal));
        }
    }

    private static int countPlaceholders(String value) {
        Matcher matcher = FORMAT_SPECIFIER.matcher(value);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static JsonObject loadLangJson(String path, Gson gson) throws Exception {
        try (InputStream stream = PaveletMessagesTest.class.getResourceAsStream(path)) {
            if (stream == null) {
                return null;
            }
            return gson.fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), JsonObject.class);
        }
    }
}
