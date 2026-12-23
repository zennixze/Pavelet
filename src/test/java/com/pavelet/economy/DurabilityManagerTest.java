package com.pavelet.economy;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DurabilityManagerTest {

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
    @DisplayName("shouldMutate returns false when states are identical (zero-waste idempotency)")
    void testShouldMutateIdenticalStates() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        BlockState path = Blocks.DIRT_PATH.defaultBlockState();

        assertThat(DurabilityManager.shouldMutate(grass, grass)).isFalse();
        assertThat(DurabilityManager.shouldMutate(dirt, dirt)).isFalse();
        assertThat(DurabilityManager.shouldMutate(path, path)).isFalse();
        assertThat(DurabilityManager.shouldMutate(null, null)).isFalse();
    }

    @Test
    @DisplayName("shouldMutate returns true when states differ")
    void testShouldMutateDifferentStates() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState path = Blocks.DIRT_PATH.defaultBlockState();
        BlockState cobblestone = Blocks.COBBLESTONE.defaultBlockState();

        assertThat(DurabilityManager.shouldMutate(grass, path)).isTrue();
        assertThat(DurabilityManager.shouldMutate(grass, cobblestone)).isTrue();
        assertThat(DurabilityManager.shouldMutate(null, grass)).isTrue();
        assertThat(DurabilityManager.shouldMutate(grass, null)).isTrue();
    }

    @Test
    @DisplayName("applyToolDamage does nothing when player is in creative mode")
    void testCreativeModeNoDamage() {
        ItemStack shovel = createDamageableTool(Items.DIAMOND_SHOVEL, 1561);
        int initialDamage = shovel.getDamageValue();

        DurabilityManager.applyToolDamage(null, shovel, 5, true);

        assertThat(shovel.getDamageValue()).isEqualTo(initialDamage);
    }

    @Test
    @DisplayName("applyToolDamage applies wear in survival mode")
    void testSurvivalModeAppliesDamage() {
        ItemStack shovel = createDamageableTool(Items.IRON_SHOVEL, 250);

        DurabilityManager.applyToolDamage(null, shovel, 1, false);
        assertThat(shovel.getDamageValue()).isEqualTo(1);

        DurabilityManager.applyToolDamage(null, shovel, 3, false);
        assertThat(shovel.getDamageValue()).isEqualTo(4);
    }

    @Test
    @DisplayName("applyToolDamage does nothing when damage is 0 or negative")
    void testZeroOrNegativeDamage() {
        ItemStack shovel = createDamageableTool(Items.WOODEN_SHOVEL, 59);

        DurabilityManager.applyToolDamage(null, shovel, 0, false);
        DurabilityManager.applyToolDamage(null, shovel, -2, false);

        assertThat(shovel.getDamageValue()).isEqualTo(0);
    }

    @Test
    @DisplayName("applyToolDamage does nothing on null or non-damageable items")
    void testNonDamageableItems() {
        ItemStack stoneStack = new ItemStack(Items.STONE, 64);
        stoneStack.set(DataComponents.DAMAGE, 0);

        DurabilityManager.applyToolDamage(null, stoneStack, 5, false);
        assertThat(stoneStack.getDamageValue()).isEqualTo(0);

        // Null stack shouldn't throw exception
        DurabilityManager.applyToolDamage(null, null, 5, false);
    }

    @Test
    @DisplayName("applyToolDamage does nothing when consumeToolDurability config is false")
    void testConfigDisablesDurability() {
        com.pavelet.config.PaveletConfig config = new com.pavelet.config.PaveletConfig();
        config.consumeToolDurability = false;
        com.pavelet.config.PaveletConfig.setInstance(config);
        try {
            ItemStack shovel = createDamageableTool(Items.IRON_SHOVEL, 250);
            DurabilityManager.applyToolDamage(null, shovel, 5, false);
            assertThat(shovel.getDamageValue()).isEqualTo(0);
        } finally {
            com.pavelet.config.PaveletConfig.setInstance(new com.pavelet.config.PaveletConfig());
        }
    }
}
