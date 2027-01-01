package com.pavelet.economy;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ToolDurabilityValidatorTest {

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

    private ItemStack createDamageableTool(Item item, int maxDamage) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.MAX_DAMAGE, maxDamage);
        stack.set(DataComponents.DAMAGE, 0);
        return stack;
    }

    @Test
    @DisplayName("validateToolDurability fails when shovel durability is insufficient")
    void testValidateToolDurabilityInsufficient() {
        SimpleContainer inv = new SimpleContainer(36);
        ItemStack shovel = createDamageableTool(Items.WOODEN_SHOVEL, 59);
        shovel.setDamageValue(54); // 5 remaining
        inv.setItem(0, shovel);

        List<BlockPos> positions = new ArrayList<>();
        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        BlockState dirtPath = Blocks.DIRT_PATH.defaultBlockState();
        for (int i = 0; i < 10; i++) {
            BlockPos pos = new BlockPos(i, 64, 0);
            positions.add(pos);
            targets.put(pos, dirtPath);
        }

        InventoryValidator.ToolDurabilityValidation result =
                InventoryValidator.validateToolDurability(null, inv, positions, targets, false);
        assertThat(result.passed()).isFalse();
    }

    @Test
    @DisplayName("validateToolDurability passes with pooled durability from multiple shovels")
    void testValidateToolDurabilityPooled() {
        SimpleContainer inv = new SimpleContainer(36);
        ItemStack shovel1 = createDamageableTool(Items.WOODEN_SHOVEL, 59);
        shovel1.setDamageValue(29); // 30 remaining
        ItemStack shovel2 = createDamageableTool(Items.WOODEN_SHOVEL, 59);
        shovel2.setDamageValue(29); // 30 remaining
        inv.setItem(0, shovel1);
        inv.setItem(1, shovel2);

        List<BlockPos> positions = new ArrayList<>();
        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        BlockState dirtPath = Blocks.DIRT_PATH.defaultBlockState();
        for (int i = 0; i < 50; i++) {
            BlockPos pos = new BlockPos(i, 64, 0);
            positions.add(pos);
            targets.put(pos, dirtPath);
        }

        InventoryValidator.ToolDurabilityValidation result =
                InventoryValidator.validateToolDurability(null, inv, positions, targets, false);
        assertThat(result.passed()).isTrue();
    }

    @Test
    @DisplayName("validateToolDurability is skipped in creative mode")
    void testValidateToolDurabilityCreative() {
        InventoryValidator.ToolDurabilityValidation result =
                InventoryValidator.validateToolDurability(null, null, List.of(), Map.of(), true);
        assertThat(result.passed()).isTrue();
    }

    @Test
    @DisplayName("requireCorrectToolType=false pools any mining/digging tool (including netherite shovel when bound is wooden shovel) and grants 0 wear for non-damageable bound tool")
    void testFlexibleToolDurabilityWhenRequireCorrectToolTypeFalse() {
        List<BlockPos> positions = new ArrayList<>();
        Map<BlockPos, BlockState> targets = new LinkedHashMap<>();
        BlockState cobble = Blocks.COBBLESTONE.defaultBlockState();
        for (int i = 0; i < 10; i++) {
            BlockPos pos = new BlockPos(i, 64, 0);
            positions.add(pos);
            targets.put(pos, cobble);
        }

        // Case 1: Only a worn wooden shovel (4 dur) + unrelated sword -> fails (needs 10) with generic "tools" label
        SimpleContainer shortInv = new SimpleContainer(9);
        ItemStack wornShovel = createDamageableTool(Items.WOODEN_SHOVEL, 59);
        wornShovel.setDamageValue(55); // 4 left
        shortInv.setItem(0, wornShovel);
        shortInv.setItem(1, createDamageableTool(Items.DIAMOND_SWORD, 1561)); // unrelated sword must not be counted

        var boundId = Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel");
        var failRes = ToolDurabilityValidator.validateToolDurability(
                null, shortInv, positions, targets, false, true, false, boundId);
        assertThat(failRes.passed()).isFalse();
        assertThat(failRes.summaries()).containsKey(ToolRequirementResolver.GENERIC_TOOL_TYPE);

        // Case 2: Adding a Netherite Shovel passes even though bound tool is wooden_shovel
        shortInv.setItem(2, createDamageableTool(Items.NETHERITE_SHOVEL, 2031));
        var passRes = ToolDurabilityValidator.validateToolDurability(
                null, shortInv, positions, targets, false, true, false, boundId);
        assertThat(passRes.passed()).isTrue();
        assertThat(passRes.summaries().get(ToolRequirementResolver.GENERIC_TOOL_TYPE).durabilityAvailable())
                .isEqualTo(2035);

        // Case 3: Non-damageable bound tool (stick) -> 0 durability required, always passes
        SimpleContainer stickInv = new SimpleContainer(9);
        stickInv.setItem(0, new ItemStack(Items.STICK, 1));
        var stickId = Identifier.fromNamespaceAndPath("minecraft", "stick");
        var stickRes = ToolDurabilityValidator.validateToolDurability(
                null, stickInv, positions, targets, false, true, false, stickId);
        assertThat(stickRes.passed()).isTrue();
    }
}
