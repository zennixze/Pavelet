package com.pavelet.server;

import com.pavelet.TestCompat;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.server.interaction.ServerFeedbackFormatter;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ServerFeedbackFormatterTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap defaultComponents = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 99)
                .build();
        for (Item item : BuiltInRegistries.ITEM) {
            Holder.Reference<Item> holder = item.builtInRegistryHolder();
            if (holder != null && !holder.areComponentsBound()) {
                holder.bindComponents(defaultComponents);
            }
        }
    }

    @Test
    @DisplayName("createMaterialErrorChat should produce multi-line component with click actions")
    void testMaterialErrorComponent() {
        Map<Item, InventoryValidator.MaterialRequirement> reqs = Map.of(
                Items.COBBLESTONE, new InventoryValidator.MaterialRequirement(Items.COBBLESTONE, 20, 8)
        );

        Component comp = ServerFeedbackFormatter.createMaterialErrorChat(reqs);
        assertNotNull(comp);
        String text = comp.getString();
        assertTrue(text.contains("Cobblestone"), () -> "Actual text was: [" + text + "]");
        assertTrue(text.contains("12 missing"), () -> "Actual text was: [" + text + "]");
        assertTrue(text.contains("View Status"));
        assertTrue(text.contains("Clear Waypoints"));

        // Verify click actions exist in siblings
        var flat = TestCompat.flattenComponent(comp);
        boolean hasStatusClick = flat.stream().anyMatch(c -> {
            ClickEvent click = c.getStyle().getClickEvent();
            return click instanceof ClickEvent.RunCommand run && run.command().equals("/pvl status");
        });
        boolean hasClearClick = flat.stream().anyMatch(c -> {
            ClickEvent click = c.getStyle().getClickEvent();
            return click instanceof ClickEvent.RunCommand run && run.command().equals("/pvl clear");
        });
        boolean hasHover = flat.stream().anyMatch(c -> c.getStyle().getHoverEvent() != null);

        assertTrue(hasStatusClick, "Should contain /pvl status ClickEvent");
        assertTrue(hasClearClick, "Should contain /pvl clear ClickEvent");
        assertTrue(hasHover, "Should contain HoverEvent");
    }

    @Test
    @DisplayName("createPathStartNotification should contain cancel action button")
    void testPathStartNotification() {
        Component comp = ServerFeedbackFormatter.createPathStartNotification(3);
        assertNotNull(comp);
        String text = comp.getString();
        assertTrue(text.contains("3"));
        assertTrue(text.contains("Cancel"));

        var flat = TestCompat.flattenComponent(comp);
        boolean hasCancelClick = flat.stream().anyMatch(c -> {
            ClickEvent click = c.getStyle().getClickEvent();
            return click instanceof ClickEvent.RunCommand run && run.command().equals("/pvl cancel");
        });
        boolean hasHover = flat.stream().anyMatch(c -> c.getStyle().getHoverEvent() != null);

        assertTrue(hasCancelClick, "Should contain /pvl cancel ClickEvent");
        assertTrue(hasHover, "Should contain HoverEvent");
    }

    @Test
    @DisplayName("createPreviousTaskWarningChat should contain confirm action button")
    void testPreviousTaskWarningChat() {
        Component comp = ServerFeedbackFormatter.createPreviousTaskWarningChat();
        assertNotNull(comp);
        String text = comp.getString();
        assertTrue(text.contains("still in progress"));
        assertTrue(text.contains("5 seconds"));
        assertTrue(text.contains("Cancel & Start"));

        boolean hasConfirmClick = TestCompat.flattenComponent(comp).stream().anyMatch(c -> {
            ClickEvent click = c.getStyle().getClickEvent();
            return click instanceof ClickEvent.RunCommand run && run.command().equals("/pvl confirm");
        });
        assertTrue(hasConfirmClick, "Should contain /pvl confirm ClickEvent");
    }

    @Test
    @DisplayName("createPreviousTaskCancelledNotification should produce refund notification")
    void testPreviousTaskCancelledNotification() {
        Component comp = ServerFeedbackFormatter.createPreviousTaskCancelledNotification();
        assertNotNull(comp);
        String text = comp.getString();
        assertTrue(text.contains("cancelled"));
        assertTrue(text.contains("refunded"));

        Component noRefund = ServerFeedbackFormatter.createPreviousTaskCancelledNotification(false);
        assertNotNull(noRefund);
        String noRefundText = noRefund.getString();
        assertTrue(noRefundText.contains("cancelled"));
        assertFalse(noRefundText.contains("refunded"));
    }
}
