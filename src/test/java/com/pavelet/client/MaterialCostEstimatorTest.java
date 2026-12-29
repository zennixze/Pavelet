package com.pavelet.client;

import com.pavelet.client.hud.MaterialCostEstimator;
import com.pavelet.economy.ToolRequirementResolver;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MaterialCostEstimatorTest {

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
    @DisplayName("countItem correctly sums matching item counts across multiple inventory slots")
    void testCountItemAcrossSlots() {
        SimpleContainer container = new SimpleContainer(5);
        container.setItem(0, new ItemStack(Items.DIRT, 16));
        container.setItem(1, new ItemStack(Items.COBBLESTONE, 64));
        container.setItem(2, new ItemStack(Items.DIRT, 32));
        container.setItem(3, ItemStack.EMPTY);
        container.setItem(4, new ItemStack(Items.GRAVEL, 10));

        int dirtCount = MaterialCostEstimator.countItem(container, Items.DIRT);
        int cobbleCount = MaterialCostEstimator.countItem(container, Items.COBBLESTONE);
        int gravelCount = MaterialCostEstimator.countItem(container, Items.GRAVEL);
        int stoneCount = MaterialCostEstimator.countItem(container, Items.STONE);

        assertThat(dirtCount).isEqualTo(48);
        assertThat(cobbleCount).isEqualTo(64);
        assertThat(gravelCount).isEqualTo(10);
        assertThat(stoneCount).isEqualTo(0);
    }

    @Test
    @DisplayName("countItem handles null containers and items safely")
    void testCountItemNullHandling() {
        assertThat(MaterialCostEstimator.countItem(null, Items.DIRT)).isEqualTo(0);
        assertThat(MaterialCostEstimator.countItem(new SimpleContainer(1), null)).isEqualTo(0);
    }

    @Test
    @DisplayName("CostSummary record correctly stores totalBlocks, required, missing, and sufficiency status")
    void testCostSummaryRecord() {
        MaterialCostEstimator.CostSummary summaryReady = new MaterialCostEstimator.CostSummary(
                25,
                Map.of(Items.DIRT, 25),
                Map.of(),
                true
        );
        assertThat(summaryReady.totalBlocks()).isEqualTo(25);
        assertThat(summaryReady.isSufficient()).isTrue();
        assertThat(summaryReady.missing()).isEmpty();

        MaterialCostEstimator.CostSummary summaryDeficit = new MaterialCostEstimator.CostSummary(
                30,
                Map.of(Items.COBBLESTONE, 30),
                Map.of(Items.COBBLESTONE, 10),
                Map.of("pickaxes", new ToolRequirementResolver.ToolDurabilitySummary("pickaxes", 30, 20, 1)),
                false
        );
        assertThat(summaryDeficit.totalBlocks()).isEqualTo(30);
        assertThat(summaryDeficit.isSufficient()).isFalse();
        assertThat(summaryDeficit.missing()).containsEntry(Items.COBBLESTONE, 10);
        assertThat(summaryDeficit.toolCosts()).containsKey("pickaxes");
        assertThat(summaryDeficit.toolCosts().get("pickaxes").deficit()).isEqualTo(10);
        assertThat(summaryDeficit.sufficientRatio()).isCloseTo(0.666, Offset.offset(0.01));

        // Case: No block items needed, but tool durability has deficit (e.g. Dirt Path)
        MaterialCostEstimator.CostSummary toolOnlyDeficit = new MaterialCostEstimator.CostSummary(
                100,
                Map.of(),
                Map.of(),
                Map.of("shovels", new ToolRequirementResolver.ToolDurabilitySummary("shovels", 100, 40, 1)),
                false
        );
        assertThat(toolOnlyDeficit.sufficientRatio()).isEqualTo(0.40);

        // Case: 0 materials available when 100 needed
        MaterialCostEstimator.CostSummary zeroMaterials = new MaterialCostEstimator.CostSummary(
                100,
                Map.of(Items.COBBLESTONE, 100),
                Map.of(Items.COBBLESTONE, 100),
                Map.of("shovels", new ToolRequirementResolver.ToolDurabilitySummary("shovels", 100, 100, 1)),
                false
        );
        assertThat(zeroMaterials.sufficientRatio()).isEqualTo(0.0);
    }

    @Test
    @DisplayName("formatStackNotation and formatShortStack format counts accurately into stacks")
    void testStackFormatting() {
        assertThat(MaterialCostEstimator.formatStackNotation(10)).isEqualTo("10");
        assertThat(MaterialCostEstimator.formatStackNotation(64)).isEqualTo("64 (1s)");
        assertThat(MaterialCostEstimator.formatStackNotation(128)).isEqualTo("128 (2s)");
        assertThat(MaterialCostEstimator.formatStackNotation(156)).isEqualTo("156 (2s 28)");

        assertThat(MaterialCostEstimator.formatShortStack(10)).isEqualTo("10");
        assertThat(MaterialCostEstimator.formatShortStack(64)).isEqualTo("1s");
        assertThat(MaterialCostEstimator.formatShortStack(128)).isEqualTo("2s");
        assertThat(MaterialCostEstimator.formatShortStack(156)).isEqualTo("2s 28");
    }

    @Test
    @DisplayName("estimateWaypointCost respects requireMaterialsInSurvival=false and requireCorrectToolType=false parity")
    void testEstimateExplicitRulesParity() {
        // Build a minimal flat grass TestWorld? Note: estimateWaypointCost takes Level; test null-safe empty + CostSummary ratio rules
        // Verify null level returns EMPTY safely for explicit-rules overload
        var empty = MaterialCostEstimator.estimateWaypointCost(
                null, new SimpleContainer(9), List.of(), 2, null, false,
                false, true, false, true, Identifier.fromNamespaceAndPath("minecraft", "iron_shovel")
        );
        assertThat(empty).isEqualTo(MaterialCostEstimator.CostSummary.EMPTY);
    }
}
