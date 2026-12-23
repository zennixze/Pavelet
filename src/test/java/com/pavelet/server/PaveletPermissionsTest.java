package com.pavelet.server;

import com.pavelet.server.permission.PaveletPermissions;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletPermissionsTest {

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    @DisplayName("Permission constants match expected permission node strings")
    void testPermissionConstants() {
        assertThat(PaveletPermissions.PAVELET_USE).isEqualTo("pavelet.use");
        assertThat(PaveletPermissions.PAVELET_WAYPOINT_USE).isEqualTo("pavelet.waypoint.use");
        assertThat(PaveletPermissions.PAVELET_ADMIN).isEqualTo("pavelet.admin");
    }

    @Test
    @DisplayName("check method handles null source and null player safely")
    void testNullSafety() {
        assertThat(PaveletPermissions.check((CommandSourceStack) null, PaveletPermissions.PAVELET_USE, 0)).isFalse();
        assertThat(PaveletPermissions.check((CommandSourceStack) null, PaveletPermissions.PAVELET_USE)).isFalse();
        assertThat(PaveletPermissions.check((Player) null, PaveletPermissions.PAVELET_USE, 0)).isFalse();
        assertThat(PaveletPermissions.check((Player) null, PaveletPermissions.PAVELET_USE)).isFalse();
    }

    @Test
    @DisplayName("Converts integer OP levels to corresponding PermissionLevel enum values")
    void testToPermissionLevel() {
        assertThat(PaveletPermissions.toPermissionLevel(0)).isEqualTo(PermissionLevel.ALL);
        assertThat(PaveletPermissions.toPermissionLevel(-1)).isEqualTo(PermissionLevel.ALL);
        assertThat(PaveletPermissions.toPermissionLevel(1)).isEqualTo(PermissionLevel.MODERATORS);
        assertThat(PaveletPermissions.toPermissionLevel(2)).isEqualTo(PermissionLevel.GAMEMASTERS);
        assertThat(PaveletPermissions.toPermissionLevel(3)).isEqualTo(PermissionLevel.ADMINS);
        assertThat(PaveletPermissions.toPermissionLevel(4)).isEqualTo(PermissionLevel.OWNERS);
        assertThat(PaveletPermissions.toPermissionLevel(10)).isEqualTo(PermissionLevel.OWNERS);
    }

    @Test
    @DisplayName("Validates fallback permission checks on CommandSourceStack")
    void testCommandSourceStackFallbackPermissions() {
        CommandSourceStack allPermsSource = new CommandSourceStack(
                CommandSource.NULL,
                Vec3.ZERO,
                Vec2.ZERO,
                null,
                PermissionSet.ALL_PERMISSIONS,
                "Admin",
                Component.literal("Admin"),
                null,
                null
        );

        CommandSourceStack noPermsSource = new CommandSourceStack(
                CommandSource.NULL,
                Vec3.ZERO,
                Vec2.ZERO,
                null,
                PermissionSet.NO_PERMISSIONS,
                "Player",
                Component.literal("Player"),
                null,
                null
        );

        assertThat(PaveletPermissions.check(allPermsSource, PaveletPermissions.PAVELET_USE, 0)).isTrue();
        assertThat(PaveletPermissions.check(allPermsSource, PaveletPermissions.PAVELET_USE)).isTrue();
        assertThat(PaveletPermissions.check(allPermsSource, PaveletPermissions.PAVELET_ADMIN, 2)).isTrue();

        assertThat(PaveletPermissions.check(noPermsSource, PaveletPermissions.PAVELET_USE, 0)).isTrue();
        assertThat(PaveletPermissions.check(noPermsSource, PaveletPermissions.PAVELET_USE)).isTrue();
        assertThat(PaveletPermissions.check(noPermsSource, PaveletPermissions.PAVELET_ADMIN, 2)).isFalse();
    }

    @Test
    @DisplayName("OP level 1 (MODERATORS) is rejected by OP level 2 fallback while OP level 2 (GAMEMASTERS) passes")
    void testFallbackHonorsExactOpLevel() {
        PermissionSet modOnly = perm -> perm instanceof net.minecraft.server.permissions.Permission.HasCommandLevel hcl
                && hcl.level().isEqualOrHigherThan(PermissionLevel.ALL)
                && !hcl.level().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
        PermissionSet gmLevel = perm -> perm instanceof net.minecraft.server.permissions.Permission.HasCommandLevel hcl
                && !hcl.level().isEqualOrHigherThan(PermissionLevel.ADMINS);

        CommandSourceStack op1Source = new CommandSourceStack(
                CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, modOnly,
                "Op1", Component.literal("Op1"), null, null
        );
        CommandSourceStack op2Source = new CommandSourceStack(
                CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, gmLevel,
                "Op2", Component.literal("Op2"), null, null
        );

        assertThat(PaveletPermissions.check(op1Source, PaveletPermissions.PAVELET_USE, 0)).isTrue();
        assertThat(PaveletPermissions.check(op1Source, PaveletPermissions.PAVELET_ADMIN, 2)).isFalse();
        assertThat(PaveletPermissions.check(op2Source, PaveletPermissions.PAVELET_ADMIN, 2)).isTrue();
    }
}
