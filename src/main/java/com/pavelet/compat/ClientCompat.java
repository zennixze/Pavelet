package com.pavelet.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionHand;
//? if >=26.3 {
import net.minecraft.world.item.component.SwingAnimation;
//?}
import net.minecraft.world.phys.Vec3;

/**
 * Small version-compatibility bridge for client-only Minecraft APIs that differ across 26.1–26.4.
 */
public final class ClientCompat {

    private static final float DEFAULT_UI_SOUND_VOLUME = 0.25F;

    private ClientCompat() {
        // Utility class
    }

    public static void setScreen(Minecraft client, Screen screen) {
        if (client == null) {
            return;
        }
        //? if >=26.2 {
        if (client.gui != null) {
            client.gui.setScreen(screen);
        }
        //?} else {
        /*client.setScreen(screen);
        *///?}
    }

    public static Screen getScreen(Minecraft client) {
        if (client == null) {
            return null;
        }
        //? if >=26.2 {
        return client.gui != null ? client.gui.screen() : null;
        //?} else {
        /*return client.screen;
        *///?}
    }

    public static boolean hasScreenOrOverlay(Minecraft client) {
        if (client == null) {
            return false;
        }
        //? if >=26.2 {
        return client.gui != null && (client.gui.screen() != null || client.gui.overlay() != null);
        //?} else {
        /*return client.screen != null || client.getOverlay() != null;
        *///?}
    }

    public static void setOverlayMessage(Minecraft client, Component message, boolean animateColor) {
        if (client == null || client.gui == null) {
            return;
        }
        //? if >=26.2 {
        client.gui.hud.setOverlayMessage(message, animateColor);
        //?} else {
        /*client.gui.setOverlayMessage(message, animateColor);
        *///?}
    }

    public static Vec3 getCameraPosition(Minecraft client) {
        if (client == null || client.gameRenderer == null) {
            return null;
        }
        //? if >=26.2 {
        return client.gameRenderer.mainCamera() != null ? client.gameRenderer.mainCamera().position() : null;
        //?} else {
        /*return client.gameRenderer.getMainCamera() != null ? client.gameRenderer.getMainCamera().position() : null;
        *///?}
    }

    public static void playUiSound(Minecraft client, Holder<SoundEvent> sound, float pitch) {
        if (client == null || sound == null) {
            return;
        }
        //? if >=26.4 {
        client.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, DEFAULT_UI_SOUND_VOLUME));
        //?} else {
        /*client.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
        *///?}
    }

    public static boolean isWidgetVisible(AbstractWidget widget) {
        if (widget == null) {
            return false;
        }
        //? if >=26.4 {
        return widget.isVisible();
        //?} else {
        /*return widget.visible;
        *///?}
    }

    public static void swingHand(LocalPlayer player, InteractionHand hand) {
        if (player == null || hand == null) {
            return;
        }
        //? if >=26.3 {
        player.swing(hand, SwingAnimation.DEFAULT, false);
        //?} else {
        /*player.swing(hand);
        *///?}
    }
}
