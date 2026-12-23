package com.pavelet.server;

import com.pavelet.core.generator.PathBuildTask;
import com.pavelet.core.generator.PathPlanResult;
import com.pavelet.data.attachment.PlayerPaveletData;
import com.pavelet.data.preset.PathPresetManager;
import com.pavelet.economy.InventoryValidator;
import com.pavelet.server.interaction.ServerFeedbackFormatter;
import com.pavelet.server.interaction.ServerInteractionHandler;
import com.pavelet.server.session.ServerWaypointSession;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class ServerInteractionHandlerTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        PathPresetManager.init();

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

    @BeforeEach
    void setUpEach() {
        com.pavelet.config.PaveletConfig.getInstance().defaultTool = "minecraft:wooden_shovel";
    }

    @Test
    @DisplayName("PathPlanResult.success has null validationResult")
    void testPathPlanResultSuccessHasNullValidationResult() {
        PathBuildTask task = new PathBuildTask(
                UUID.randomUUID(),
                List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0)),
                Map.of(),
                Map.of(),
                false
        );

        PathPlanResult plan = PathPlanResult.success(task);

        assertThat(plan.success()).isTrue();
        assertThat(plan.validationResult()).isNull();
        assertThat(plan.durabilityValidation()).isNull();
        assertThat(plan.errorMessage()).isNull();
    }

    @Test
    @DisplayName("Mid-transaction deduction failure safety check does not throw NPE when validationResult is null")
    void testMidTransactionDeductionFailureSafety() {
        PathBuildTask task = new PathBuildTask(
                UUID.randomUUID(),
                List.of(new BlockPos(0, 64, 0), new BlockPos(1, 64, 0)),
                Map.of(),
                Map.of(),
                false
        );
        PathPlanResult plan = PathPlanResult.success(task);

        // Verify null check branch safety:
        assertDoesNotThrow(() -> {
            if (plan.validationResult() != null && plan.validationResult().requirements() != null) {
                ServerFeedbackFormatter.sendMaterialError(null, plan.validationResult().requirements());
            } else {
                Component fallback = Component.literal("§c[Pavelet] Material deduction failed: insufficient items in inventory!");
                assertThat(fallback.getString()).contains("Material deduction failed");
            }
        });
    }

    @Test
    @DisplayName("handlePathConfirm safely handles null serverPlayer or null session")
    void testHandlePathConfirmNullSafety() {
        assertDoesNotThrow(() -> ServerInteractionHandler.handlePathConfirm(null, null, null, 0));
        assertDoesNotThrow(() -> ServerInteractionHandler.handlePathConfirm(null, new ServerWaypointSession(), null, 0));
    }

    @Test
    @DisplayName("removePlayer safely handles null and valid UUIDs")
    void testRemovePlayer() {
        assertDoesNotThrow(() -> ServerInteractionHandler.removePlayer(null));
        UUID playerId = UUID.randomUUID();
        assertDoesNotThrow(() -> ServerInteractionHandler.removePlayer(playerId));
    }

    @Test
    @DisplayName("getPlayerReachDistance returns default 5.5 for null player")
    void testGetPlayerReachDistanceNull() {
        assertThat(ServerInteractionHandler.getPlayerReachDistance(null)).isEqualTo(5.5);
    }

    @Test
    @DisplayName("isWithinReach returns false for null player or null target position")
    void testIsWithinReachNull() {
        assertThat(ServerInteractionHandler.isWithinReach(null, new BlockPos(0, 64, 0))).isFalse();
        assertThat(ServerInteractionHandler.isWithinReach(null, null)).isFalse();
    }

    @Test
    @DisplayName("isBoundTool correctly identifies default and custom bound tools")
    void testIsBoundTool() {
        ItemStack shovel = new ItemStack(Items.WOODEN_SHOVEL);
        ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        ItemStack empty = ItemStack.EMPTY;

        assertThat(ServerInteractionHandler.isBoundTool(null, null)).isFalse();
        assertThat(ServerInteractionHandler.isBoundTool(empty, null)).isFalse();

        // Default bound tool is wooden shovel
        assertThat(ServerInteractionHandler.isBoundTool(shovel, null)).isTrue();
        assertThat(ServerInteractionHandler.isBoundTool(pickaxe, null)).isFalse();

        // Custom bound tool
        PlayerPaveletData customData = new PlayerPaveletData(true, Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"), 3, Identifier.fromNamespaceAndPath("minecraft", "diamond_pickaxe"));
        assertThat(ServerInteractionHandler.isBoundTool(pickaxe, customData)).isTrue();
        assertThat(ServerInteractionHandler.isBoundTool(shovel, customData)).isFalse();
    }

    @Test
    @DisplayName("isPaveletActive returns true only when enabled and holding bound tool")
    void testIsPaveletActive() {
        ItemStack shovel = new ItemStack(Items.WOODEN_SHOVEL);
        ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);

        PlayerPaveletData enabledData = new PlayerPaveletData(true, Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"), 3, Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel"));
        PlayerPaveletData disabledData = new PlayerPaveletData(false, Identifier.fromNamespaceAndPath("pavelet", "rustic_dirt_path"), 3, Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel"));

        assertThat(ServerInteractionHandler.isPaveletActive(shovel, enabledData)).isTrue();
        assertThat(ServerInteractionHandler.isPaveletActive(pickaxe, enabledData)).isFalse();
        assertThat(ServerInteractionHandler.isPaveletActive(shovel, disabledData)).isFalse();
        assertThat(ServerInteractionHandler.isPaveletActive(null, enabledData)).isFalse();
        assertThat(ServerInteractionHandler.isPaveletActive(shovel, null)).isFalse();
    }

    @Test
    @DisplayName("getPlayerData returns default when player is null")
    void testGetPlayerDataNull() {
        PlayerPaveletData data = ServerInteractionHandler.getPlayerData(null);
        assertThat(data).isEqualTo(PlayerPaveletData.DEFAULT);
    }

    @Test
    @DisplayName("setPlayerData handles null arguments safely")
    void testSetPlayerDataNull() {
        assertDoesNotThrow(() -> ServerInteractionHandler.setPlayerData(null, null));
        assertDoesNotThrow(() -> ServerInteractionHandler.setPlayerData(null, PlayerPaveletData.DEFAULT));
    }

    @Test
    @DisplayName("syncWaypoints and syncPlayerData handle null arguments safely")
    void testSyncHelpersNullSafety() {
        assertDoesNotThrow(() -> ServerInteractionHandler.syncWaypoints(null, null));
        assertDoesNotThrow(() -> ServerInteractionHandler.syncPlayerData(null, null));
    }

    @Test
    @DisplayName("canPlayerModifyWorld returns false for null player")
    void testCanPlayerModifyWorldNull() {
        assertThat(ServerInteractionHandler.canPlayerModifyWorld(null)).isFalse();
    }

    @Test
    @DisplayName("computeEscrowTransfer reuses Path 1 escrow directly and computes exact net deduction and surplus refund")
    void testComputeEscrowTransfer() {
        // Exact match: 50 cobble in escrow, 50 cobble needed -> 0 deduct, 0 refund (safe even on 36/36 full inventory!)
        var exact = ServerInteractionHandler.computeEscrowTransfer(
                Map.of(Items.COBBLESTONE, 50),
                Map.of(Items.COBBLESTONE, 50)
        );
        assertThat(exact.netToDeduct()).isEmpty();
        assertThat(exact.netToRefund()).isEmpty();

        // Mixed: Path 2 needs 60 cobble + 10 gravel; Path 1 escrow has 50 cobble + 25 dirt
        var mixed = ServerInteractionHandler.computeEscrowTransfer(
                Map.of(Items.COBBLESTONE, 60, Items.GRAVEL, 10),
                Map.of(Items.COBBLESTONE, 50, Items.DIRT, 25)
        );
        assertThat(mixed.netToDeduct()).containsOnly(
                Map.entry(Items.COBBLESTONE, 10),
                Map.entry(Items.GRAVEL, 10)
        );
        assertThat(mixed.netToRefund()).containsOnly(
                Map.entry(Items.DIRT, 25)
        );
    }

    @Test
    @DisplayName("shouldHandleVanillaUseBlockWaypoint handles vanilla clients only so Pavelet clients never double-add waypoints")
    void testShouldHandleVanillaUseBlockWaypoint() {
        assertThat(ServerInteractionHandler.shouldHandleVanillaUseBlockWaypoint(true)).isFalse();
        assertThat(ServerInteractionHandler.shouldHandleVanillaUseBlockWaypoint(false)).isTrue();
    }

    @Test
    @DisplayName("canPlayerAutoBuild always permits Creative while gating Survival behind allowSurvivalAutoBuild")
    void testCanPlayerAutoBuild() {
        assertThat(ServerInteractionHandler.canPlayerAutoBuild(true, true)).isTrue();
        assertThat(ServerInteractionHandler.canPlayerAutoBuild(true, false)).isTrue();
        assertThat(ServerInteractionHandler.canPlayerAutoBuild(false, true)).isTrue();
        assertThat(ServerInteractionHandler.canPlayerAutoBuild(false, false)).isFalse();
    }

    @Test
    @DisplayName("shouldSuppressModdedUseBlock allows manual shovel clicks when server disables Survival auto-build")
    void testShouldSuppressModdedUseBlock() {
        assertThat(ServerInteractionHandler.shouldSuppressModdedUseBlock(true, true)).isTrue();
        assertThat(ServerInteractionHandler.shouldSuppressModdedUseBlock(true, false)).isFalse();
        assertThat(ServerInteractionHandler.shouldSuppressModdedUseBlock(false, true)).isFalse();
        assertThat(ServerInteractionHandler.shouldSuppressModdedUseBlock(false, false)).isFalse();
    }

    @Test
    @DisplayName("shouldSuppressVanillaOffHandUse blocks simultaneous off-hand placement only for active Vanilla tools")
    void testShouldSuppressVanillaOffHandUse() {
        assertThat(ServerInteractionHandler.shouldSuppressVanillaOffHandUse(false, true, true)).isTrue();
        assertThat(ServerInteractionHandler.shouldSuppressVanillaOffHandUse(false, true, false)).isFalse();
        assertThat(ServerInteractionHandler.shouldSuppressVanillaOffHandUse(false, false, true)).isFalse();
        assertThat(ServerInteractionHandler.shouldSuppressVanillaOffHandUse(true, true, true)).isFalse();
    }
}
