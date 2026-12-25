package com.pavelet.mixin.client;

import com.pavelet.client.command.PaveletClientCommand;
import com.pavelet.client.input.PaveletKeyBindings;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts unattended client command clicks (such as clicking [Open Menu] in /pvl help)
 * for /pvl menu and /pavelet menu so the configuration GUI opens locally in all server modes.
 */
@Mixin(ClientPacketListener.class)
public class ClientCommandInterceptMixin {

    @Inject(method = "sendUnattendedCommand", at = @At("HEAD"), cancellable = true)
    private void pavelet$onSendUnattendedCommand(String command, Screen afterActionScreen, CallbackInfo ci) {
        if (PaveletClientCommand.isOpenMenuCommand(command)) {
            PaveletKeyBindings.requestOpenMenu();
            ci.cancel();
        }
    }
}
