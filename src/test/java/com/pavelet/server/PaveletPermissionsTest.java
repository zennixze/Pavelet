package com.pavelet.server;

import com.pavelet.TestCompat;
import com.pavelet.server.permission.PaveletPermissions;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.player.Player;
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
        CommandSourceStack allPermsSource = TestCompat.createCommandSource(PermissionSet.ALL_PERMISSIONS, "Admin");
        CommandSourceStack noPermsSource = TestCompat.createCommandSource(PermissionSet.NO_PERMISSIONS, "Player");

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
        PermissionSet modOnly = perm -> perm instanceof Permission.HasCommandLevel hcl
                && hcl.level().isEqualOrHigherThan(PermissionLevel.ALL)
                && !hcl.level().isEqualOrHigherThan(PermissionLevel.GAMEMASTERS);
        PermissionSet gmLevel = perm -> perm instanceof Permission.HasCommandLevel hcl
                && !hcl.level().isEqualOrHigherThan(PermissionLevel.ADMINS);

        CommandSourceStack op1Source = TestCompat.createCommandSource(modOnly, "Op1");
        CommandSourceStack op2Source = TestCompat.createCommandSource(gmLevel, "Op2");

        assertThat(PaveletPermissions.check(op1Source, PaveletPermissions.PAVELET_USE, 0)).isTrue();
        assertThat(PaveletPermissions.check(op1Source, PaveletPermissions.PAVELET_ADMIN, 2)).isFalse();
        assertThat(PaveletPermissions.check(op2Source, PaveletPermissions.PAVELET_ADMIN, 2)).isTrue();
    }

    @Test
    @DisplayName("commandRequirement and anyCommandRequirement predicates honor OP fallback levels")
    void testCommandRequirementPredicates() {
        CommandSourceStack adminSource = TestCompat.createCommandSource(PermissionSet.ALL_PERMISSIONS, "Admin");
        CommandSourceStack playerSource = TestCompat.createCommandSource(PermissionSet.NO_PERMISSIONS, "Player");

        var useReq = PaveletPermissions.commandRequirement(PaveletPermissions.PAVELET_USE, 0);
        var adminReq = PaveletPermissions.commandRequirement(PaveletPermissions.PAVELET_ADMIN, 2);
        var rootReq = PaveletPermissions.anyCommandRequirement(
                PaveletPermissions.PAVELET_USE, 0,
                PaveletPermissions.PAVELET_WAYPOINT_USE, 0,
                PaveletPermissions.PAVELET_ADMIN, 2
        );
        var adminOnlyAnyReq = PaveletPermissions.anyCommandRequirement(
                PaveletPermissions.PAVELET_ADMIN, 2,
                PaveletPermissions.PAVELET_ADMIN, 3,
                null, 0
        );

        assertThat(useReq.test(adminSource)).isTrue();
        assertThat(useReq.test(playerSource)).isTrue();
        assertThat(adminReq.test(adminSource)).isTrue();
        assertThat(adminReq.test(playerSource)).isFalse();
        assertThat(rootReq.test(adminSource)).isTrue();
        assertThat(rootReq.test(playerSource)).isTrue();
        assertThat(adminOnlyAnyReq.test(adminSource)).isTrue();
        assertThat(adminOnlyAnyReq.test(playerSource)).isFalse();
    }
}
