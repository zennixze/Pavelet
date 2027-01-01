package com.pavelet.economy;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ToolRequirementResolverTest {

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
    @DisplayName("dirt_path on convertible soil requires shovels tag")
    void testDirtPathOnSoilRequiresShovel() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState dirtPath = Blocks.DIRT_PATH.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(grass, dirtPath))
                .isEqualTo(ItemTags.SHOVELS);
    }

    @Test
    @DisplayName("replacing soil/grass with stone requires shovels tag to dig ground")
    void testGrassToStoneRequiresShovel() {
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        BlockState stone = Blocks.STONE.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(dirt, stone))
                .isEqualTo(ItemTags.SHOVELS);

        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        BlockState cobblestone = Blocks.COBBLESTONE.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(grass, cobblestone))
                .isEqualTo(ItemTags.SHOVELS);
    }

    @Test
    @DisplayName("replacing stone ground with dirt requires pickaxes tag to mine ground")
    void testStoneToDirtRequiresPickaxe() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(stone, dirt))
                .isEqualTo(ItemTags.PICKAXES);
    }

    @Test
    @DisplayName("replacing wood planks requires axes tag")
    void testPlanksRequiresAxe() {
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState();
        BlockState gravel = Blocks.GRAVEL.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(planks, gravel))
                .isEqualTo(ItemTags.AXES);
    }

    @Test
    @DisplayName("null or air target returns null (no tool needed)")
    void testNullOrAirReturnsNull() {
        assertThat(ToolRequirementResolver.getRequiredToolTag(null, null)).isNull();
        BlockState air = Blocks.AIR.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(null, air)).isNull();
    }

    @Test
    @DisplayName("identical states return null (no mutation needed)")
    void testIdenticalStatesNoTool() {
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
        assertThat(ToolRequirementResolver.getRequiredToolTag(grass, grass)).isNull();
    }

    @Test
    @DisplayName("countTotalDurability sums remaining durability across all matching tools")
    void testCountTotalDurability() {
        SimpleContainer inv = new SimpleContainer(9);
        ItemStack shovel1 = createDamageableTool(Items.IRON_SHOVEL, 250);
        shovel1.setDamageValue(10);
        ItemStack shovel2 = createDamageableTool(Items.IRON_SHOVEL, 250);
        inv.setItem(0, shovel1);
        inv.setItem(1, shovel2);
        inv.setItem(2, new ItemStack(Items.STONE, 64));

        assertThat(ToolRequirementResolver.countTotalDurability(inv, ItemTags.SHOVELS))
                .isEqualTo(240 + 250);
    }

    @Test
    @DisplayName("findMatchingTool prioritizes the matching tool with the largest remaining durability")
    void testFindMatchingToolPrioritizesHighestDurability() {
        SimpleContainer inv = new SimpleContainer(9);
        inv.setItem(0, createDamageableTool(Items.WOODEN_SHOVEL, 59));
        inv.setItem(1, createDamageableTool(Items.IRON_PICKAXE, 250));
        ItemStack wornNetherite = createDamageableTool(Items.NETHERITE_SHOVEL, 2031);
        wornNetherite.setDamageValue(100); // 1931 remaining
        inv.setItem(2, wornNetherite);
        inv.setItem(3, createDamageableTool(Items.DIAMOND_SHOVEL, 1561));
        inv.setItem(4, createDamageableTool(Items.COPPER_SHOVEL, 190));

        assertThat(ToolRequirementResolver.findMatchingTool(inv, ItemTags.PICKAXES)).isEqualTo(1);
        assertThat(ToolRequirementResolver.findMatchingTool(inv, ItemTags.SHOVELS)).isEqualTo(2);
        assertThat(ToolRequirementResolver.findMatchingTool(inv, ItemTags.AXES)).isEqualTo(-1);

        // Unbreakable tool beats even a full Netherite tool
        ItemStack unbreakableWooden = createDamageableTool(Items.WOODEN_SHOVEL, 59);
        unbreakableWooden.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
        inv.setItem(5, unbreakableWooden);
        assertThat(ToolRequirementResolver.findMatchingTool(inv, ItemTags.SHOVELS)).isEqualTo(5);
    }

    @Test
    @DisplayName("isAnyMiningTool accepts any shovel, pickaxe, axe, hoe (including copper) and excludes swords")
    void testAnyMiningToolSelectionAndCopperSupport() {
        SimpleContainer inv = new SimpleContainer(9);
        inv.setItem(0, createDamageableTool(Items.WOODEN_SHOVEL, 59));
        inv.setItem(1, createDamageableTool(Items.DIAMOND_SWORD, 1561)); // must be excluded
        inv.setItem(2, createDamageableTool(Items.COPPER_PICKAXE, 190));
        inv.setItem(3, createDamageableTool(Items.NETHERITE_SHOVEL, 2031));

        var boundWooden = Identifier.fromNamespaceAndPath("minecraft", "wooden_shovel");
        assertThat(ToolRequirementResolver.isMatchingTool(inv.getItem(2), ItemTags.PICKAXES)).isTrue();
        assertThat(ToolRequirementResolver.findMatchingAnyTool(inv, boundWooden)).isEqualTo(3);
        assertThat(ToolRequirementResolver.countAnyMiningTools(inv, boundWooden)).isEqualTo(3);
        assertThat(ToolRequirementResolver.countAnyMiningToolDurability(inv, boundWooden))
                .isEqualTo(59 + 190 + 2031);
    }

    @Test
    @DisplayName("getRemainingDurability returns correct remaining value")
    void testGetRemainingDurability() {
        ItemStack shovel = createDamageableTool(Items.WOODEN_SHOVEL, 59);
        shovel.setDamageValue(20);
        assertThat(ToolRequirementResolver.getRemainingDurability(shovel)).isEqualTo(39);
    }

    @Test
    @DisplayName("null and empty containers return safe defaults")
    void testNullSafety() {
        assertThat(ToolRequirementResolver.countTotalDurability(null, ItemTags.SHOVELS)).isEqualTo(0);
        assertThat(ToolRequirementResolver.findMatchingTool(null, ItemTags.SHOVELS)).isEqualTo(-1);
        assertThat(ToolRequirementResolver.getRemainingDurability(null)).isEqualTo(0);
        assertThat(ToolRequirementResolver.getRemainingDurability(ItemStack.EMPTY)).isEqualTo(0);
    }

    @Test
    @DisplayName("getRequiredToolTag covers multi-biome blocks across Overworld, Nether, and End")
    void testMultiBiomeToolRequirementCoverage() {
        BlockState cobble = Blocks.COBBLESTONE.defaultBlockState();
        BlockState dirt = Blocks.DIRT.defaultBlockState();

        // Pickaxe-mined biomes
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.DEEPSLATE.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.NETHERRACK.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.END_STONE.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.TERRACOTTA.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.CALCITE.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.PACKED_ICE.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.BASALT.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.PACKED_MUD.defaultBlockState(), dirt)).isEqualTo(ItemTags.PICKAXES);

        // Shovel-dug biomes
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.SOUL_SAND.defaultBlockState(), cobble)).isEqualTo(ItemTags.SHOVELS);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.SNOW_BLOCK.defaultBlockState(), cobble)).isEqualTo(ItemTags.SHOVELS);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.CLAY.defaultBlockState(), cobble)).isEqualTo(ItemTags.SHOVELS);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.MUD.defaultBlockState(), cobble)).isEqualTo(ItemTags.SHOVELS);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.RED_SAND.defaultBlockState(), cobble)).isEqualTo(ItemTags.SHOVELS);

        // Hoe-mined biomes
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.SCULK.defaultBlockState(), cobble)).isEqualTo(ItemTags.HOES);
        assertThat(ToolRequirementResolver.getRequiredToolTag(Blocks.MOSS_BLOCK.defaultBlockState(), cobble)).isEqualTo(ItemTags.HOES);
    }

    @Test
    @DisplayName("Unbreakable tools report UNBREAKABLE_DURABILITY and never fail durability checks")
    void testUnbreakableToolDurability() {
        ItemStack unbreakableShovel = createDamageableTool(Items.DIAMOND_SHOVEL, 1561);
        unbreakableShovel.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);

        assertThat(ToolRequirementResolver.getRemainingDurability(unbreakableShovel))
                .isEqualTo(ToolRequirementResolver.UNBREAKABLE_DURABILITY);

        SimpleContainer inv = new SimpleContainer(9);
        inv.setItem(0, unbreakableShovel);
        assertThat(ToolRequirementResolver.countTotalDurability(inv, ItemTags.SHOVELS))
                .isEqualTo(ToolRequirementResolver.UNBREAKABLE_DURABILITY);
        assertThat(ToolRequirementResolver.findMatchingTool(inv, ItemTags.SHOVELS)).isEqualTo(0);
    }
}
