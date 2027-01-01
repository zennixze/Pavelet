package com.pavelet.mixin.client;

import com.pavelet.client.hud.PaveletContextualHud;
import com.pavelet.client.hud.PaveletHudOverlay;
//? if >=26.2 {
import net.minecraft.client.gui.Hud;
//?} else {
/*import net.minecraft.client.gui.Gui;
*///?}
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures server-sent and vanilla Action Bar messages trigger the temporary notification lockout
 * so {@link PaveletContextualHud} does not immediately overwrite them on the next client tick.
 */
//? if >=26.2 {
@Mixin(Hud.class)
//?} else {
/*@Mixin(Gui.class)
*///?}
public class HudOverlayMixin {

    @Inject(method = "setOverlayMessage", at = @At("HEAD"))
    private void pavelet$onSetOverlayMessage(Component message, boolean animateColor, CallbackInfo ci) {
        if (message != null && !PaveletContextualHud.isInternalHudUpdate()) {
            PaveletHudOverlay.setNotificationExpiry(PaveletHudOverlay.TEMPORARY_NOTIFICATION_DURATION_MS);
            if (message.getContents() instanceof TranslatableContents translatable
                    && "pavelet.hud.waypoint_confirmed".equals(translatable.getKey())) {
                PaveletHudOverlay.recordServerConfirmChime();
            }
        }
    }
}
