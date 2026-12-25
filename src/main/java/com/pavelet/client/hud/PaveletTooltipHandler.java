package com.pavelet.client.hud;

import com.pavelet.client.input.PaveletKeyBindings;
import com.pavelet.client.interaction.ClientInteractionHandler;
import com.pavelet.data.attachment.PlayerPaveletData;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Appends a subtle onboarding hint line to the player's currently bound Pavelet tool tooltip.
 */
@Environment(EnvType.CLIENT)
public final class PaveletTooltipHandler {

    private static boolean registered = false;

    private PaveletTooltipHandler() {}

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ItemTooltipCallback.EVENT.register((stack, tooltipContext, tooltipFlag, lines) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player == null || !ClientInteractionHandler.canUseClientInteraction(mc.player)) {
                return;
            }
            PlayerPaveletData data = ClientInteractionHandler.getPlayerData(mc.player);
            appendBoundToolTooltip(stack, data, PaveletKeyBindings.getOpenMenuKeyLabel(), lines);
        });
    }

    /**
     * Pure testable helper that appends a single non-intrusive status & control hint when hovering the bound tool.
     */
    public static void appendBoundToolTooltip(
            ItemStack stack,
            PlayerPaveletData data,
            String openMenuKeyLabel,
            List<Component> lines
    ) {
        if (stack == null || stack.isEmpty() || data == null || lines == null) {
            return;
        }
        if (!ClientInteractionHandler.isBoundTool(stack, data)) {
            return;
        }
        String menuHint = (openMenuKeyLabel != null && !openMenuKeyLabel.isBlank())
                ? "[" + openMenuKeyLabel + "]: Menu"
                : "/pvl menu";
        Component line = data.enabled()
                ? Component.translatableWithFallback(
                        "pavelet.tooltip.bound_tool_on",
                        "§6Pavelet: §aON §7(Shift+LMB: Toggle • %s)",
                        menuHint)
                : Component.translatableWithFallback(
                        "pavelet.tooltip.bound_tool_off",
                        "§6Pavelet: §7OFF (Shift+LMB: Enable • %s)",
                        menuHint);
        lines.add(line);
    }
}
