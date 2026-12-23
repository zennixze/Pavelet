package com.pavelet.mixin.client;

import com.pavelet.client.input.ScrollInputHandler;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin intercepting mouse wheel scroll events for Pavelet modifier key interactions.
 */
@Mixin(MouseHandler.class)
public class MouseScrollMixin {

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void pavelet$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (ScrollInputHandler.handleMouseScroll(vertical)) {
            ci.cancel();
        }
    }
}
