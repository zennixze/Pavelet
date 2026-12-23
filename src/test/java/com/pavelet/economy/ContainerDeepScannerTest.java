package com.pavelet.economy;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ContainerDeepScannerTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap defaultComponents = DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 64)
                .build();
        for (net.minecraft.world.item.Item item : BuiltInRegistries.ITEM) {
            Holder.Reference<net.minecraft.world.item.Item> holder = item.builtInRegistryHolder();
            if (holder != null && !holder.areComponentsBound()) {
                holder.bindComponents(defaultComponents);
            }
        }
    }

    @Test
    @DisplayName("deductMaterial successfully deducts from Shulker Box contents")
    void testDeductFromShulkerBox() {
        SimpleContainer inventory = new SimpleContainer(36);

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        ItemContainerContents contents = ItemContainerContents.fromItems(
                List.of(new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIRT, 32))
        );
        shulker.set(DataComponents.CONTAINER, contents);
        inventory.setItem(0, shulker);

        boolean success = ContainerDeepScanner.deductMaterial(inventory, Items.COBBLESTONE, 20);
        assertThat(success).isTrue();

        ItemContainerContents updated = inventory.getItem(0).get(DataComponents.CONTAINER);
        assertThat(updated).isNotNull();
        int remainingCobble = ContainerDeepScanner.countItem(inventory, Items.COBBLESTONE);
        assertThat(remainingCobble).isEqualTo(44);
    }

    @Test
    @DisplayName("deductMaterial successfully traverses and deducts from Bundle inside Shulker Box (depth 2)")
    void testDeductFromBundleInsideShulker() {
        SimpleContainer inventory = new SimpleContainer(36);

        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new net.minecraft.world.item.ItemStackTemplate(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(Items.GRAVEL),
                        30,
                        net.minecraft.core.component.DataComponentPatch.EMPTY
                )
        )));

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(bundle)));
        inventory.setItem(0, shulker);

        int initialGravel = ContainerDeepScanner.countItem(inventory, Items.GRAVEL);
        assertThat(initialGravel).isEqualTo(30);

        boolean success = ContainerDeepScanner.deductMaterial(inventory, Items.GRAVEL, 10);
        assertThat(success).isTrue();

        int afterGravel = ContainerDeepScanner.countItem(inventory, Items.GRAVEL);
        assertThat(afterGravel).isEqualTo(20);
    }

    @Test
    @DisplayName("deductBatch enforces strict all-or-nothing: missing second material aborts without deducting first material")
    void testDeductBatchAllOrNothing() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 10));
        inventory.setItem(1, new ItemStack(Items.DIRT, 4)); // Only 4 dirt, but 5 needed

        Map<net.minecraft.world.item.Item, Integer> requirements = new LinkedHashMap<>();
        requirements.put(Items.COBBLESTONE, 10);
        requirements.put(Items.DIRT, 5);

        boolean success = ContainerDeepScanner.deductBatch(inventory, requirements);
        assertThat(success).isFalse();

        // Verify Cobblestone was NOT deducted (0 mutation)
        assertThat(inventory.getItem(0).getCount()).isEqualTo(10);
        assertThat(inventory.getItem(1).getCount()).isEqualTo(4);
    }

    @Test
    @DisplayName("deductBatch succeeds and deducts all items when all requirements are met across loose and container slots")
    void testDeductBatchSuccess() {
        SimpleContainer inventory = new SimpleContainer(36);
        inventory.setItem(0, new ItemStack(Items.COBBLESTONE, 10));

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIRT, 20))));
        inventory.setItem(1, shulker);

        Map<net.minecraft.world.item.Item, Integer> requirements = new LinkedHashMap<>();
        requirements.put(Items.COBBLESTONE, 5);
        requirements.put(Items.DIRT, 15);

        boolean success = ContainerDeepScanner.deductBatch(inventory, requirements);
        assertThat(success).isTrue();

        assertThat(inventory.getItem(0).getCount()).isEqualTo(5);
        assertThat(ContainerDeepScanner.countItem(inventory, Items.DIRT)).isEqualTo(5);
    }

    @Test
    @DisplayName("Custom-named or enchanted items are protected and never counted or deducted")
    void testCustomComponentProtection() {
        SimpleContainer inventory = new SimpleContainer(36);

        ItemStack namedCobble = new ItemStack(Items.COBBLESTONE, 10);
        namedCobble.set(DataComponents.CUSTOM_NAME, Component.literal("Special Cobble"));
        inventory.setItem(0, namedCobble);

        ItemStack plainCobble = new ItemStack(Items.COBBLESTONE, 5);
        inventory.setItem(1, plainCobble);

        int count = ContainerDeepScanner.countItem(inventory, Items.COBBLESTONE);
        assertThat(count).isEqualTo(5); // Only plain cobble counted

        boolean failDeduct = ContainerDeepScanner.deductMaterial(inventory, Items.COBBLESTONE, 6);
        assertThat(failDeduct).isFalse();
        assertThat(inventory.getItem(0).getCount()).isEqualTo(10); // Named untouched
        assertThat(inventory.getItem(1).getCount()).isEqualTo(5);  // Plain untouched

        boolean okDeduct = ContainerDeepScanner.deductMaterial(inventory, Items.COBBLESTONE, 3);
        assertThat(okDeduct).isTrue();
        assertThat(inventory.getItem(0).getCount()).isEqualTo(10); // Named untouched
        assertThat(inventory.getItem(1).getCount()).isEqualTo(2);  // Plain reduced to 2
    }

    @Test
    @DisplayName("Custom-named Shulker Box is traversed for plain items inside without consuming the Shulker itself")
    void testNamedShulkerContentsTraversed() {
        SimpleContainer inventory = new SimpleContainer(36);

        ItemStack namedShulker = new ItemStack(Items.SHULKER_BOX);
        namedShulker.set(DataComponents.CUSTOM_NAME, Component.literal("Project Supplies"));
        namedShulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIRT, 64))));
        inventory.setItem(0, namedShulker);

        int dirtCount = ContainerDeepScanner.countItem(inventory, Items.DIRT);
        assertThat(dirtCount).isEqualTo(64);

        boolean success = ContainerDeepScanner.deductMaterial(inventory, Items.DIRT, 24);
        assertThat(success).isTrue();

        assertThat(ContainerDeepScanner.countItem(inventory, Items.DIRT)).isEqualTo(40);
        // Ensure Shulker Box stack itself still exists and retains its custom name
        assertThat(inventory.getItem(0).getItem()).isEqualTo(Items.SHULKER_BOX);
        assertThat(inventory.getItem(0).get(DataComponents.CUSTOM_NAME)).isEqualTo(Component.literal("Project Supplies"));
    }

    @Test
    @DisplayName("deductMaterial successfully mutates 3-level deeply nested containers and writes back to disk/NBT")
    void testDeductFromThreeLevelNestedContainer() {
        SimpleContainer inventory = new SimpleContainer(36);

        // Level 3: Inner Bundle containing 50 Sand
        ItemStack innerBundle = new ItemStack(Items.BUNDLE);
        innerBundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new net.minecraft.world.item.ItemStackTemplate(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(Items.SAND),
                        50,
                        net.minecraft.core.component.DataComponentPatch.EMPTY
                )
        )));

        // Level 2: Outer Bundle containing Inner Bundle
        ItemStack outerBundle = new ItemStack(Items.BUNDLE);
        outerBundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new net.minecraft.world.item.ItemStackTemplate(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(Items.BUNDLE),
                        1,
                        innerBundle.getComponentsPatch()
                )
        )));

        // Level 1: Shulker Box containing Outer Bundle
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(outerBundle)));
        inventory.setItem(0, shulker);

        int initialSand = ContainerDeepScanner.countItem(inventory, Items.SAND);
        assertThat(initialSand).isEqualTo(50);

        boolean success = ContainerDeepScanner.deductMaterial(inventory, Items.SAND, 20);
        assertThat(success).isTrue();

        int afterSand = ContainerDeepScanner.countItem(inventory, Items.SAND);
        assertThat(afterSand).isEqualTo(30);

        // Explicit structural NBT inspection of the Shulker Box:
        ItemContainerContents shulkerContents = inventory.getItem(0).get(DataComponents.CONTAINER);
        assertThat(shulkerContents).isNotNull();

        net.minecraft.core.NonNullList<ItemStack> shulkerSlots = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        shulkerContents.copyInto(shulkerSlots);
        ItemStack reconstructedOuterBundle = shulkerSlots.get(0);
        assertThat(reconstructedOuterBundle.getItem()).isEqualTo(Items.BUNDLE);

        BundleContents outerBundleContents = reconstructedOuterBundle.get(DataComponents.BUNDLE_CONTENTS);
        assertThat(outerBundleContents).isNotNull();
        var innerBundleTemplate = outerBundleContents.items().iterator().next();
        assertThat(innerBundleTemplate.item().value()).isEqualTo(Items.BUNDLE);

        ItemStack reconstructedInnerBundle = new ItemStack(innerBundleTemplate.item(), innerBundleTemplate.count());
        reconstructedInnerBundle.applyComponents(innerBundleTemplate.components());
        BundleContents innerBundleContents = reconstructedInnerBundle.get(DataComponents.BUNDLE_CONTENTS);
        assertThat(innerBundleContents).isNotNull();
        var sandTemplate = innerBundleContents.items().iterator().next();
        assertThat(sandTemplate.item().value()).isEqualTo(Items.SAND);
        assertThat(sandTemplate.count()).isEqualTo(30); // Verified: reduced from 50 to 30 in serialized components!
    }

    @Test
    @DisplayName("Containers nested beyond MAX_CONTAINER_DEPTH (depth > 3) are safely ignored without stack overflow")
    void testDepthLimitProtection() {
        SimpleContainer inventory = new SimpleContainer(36);

        // Level 4: Deepest Bundle
        ItemStack lvl4 = new ItemStack(Items.BUNDLE);
        lvl4.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new net.minecraft.world.item.ItemStackTemplate(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(Items.GRAVEL),
                        10,
                        net.minecraft.core.component.DataComponentPatch.EMPTY
                )
        )));

        // Level 3: Inner Bundle
        ItemStack lvl3 = new ItemStack(Items.BUNDLE);
        lvl3.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new net.minecraft.world.item.ItemStackTemplate(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(Items.BUNDLE),
                        1,
                        lvl4.getComponentsPatch()
                )
        )));

        // Level 2: Middle Bundle
        ItemStack lvl2 = new ItemStack(Items.BUNDLE);
        lvl2.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new net.minecraft.world.item.ItemStackTemplate(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.wrapAsHolder(Items.BUNDLE),
                        1,
                        lvl3.getComponentsPatch()
                )
        )));

        // Level 1: Outer Shulker
        ItemStack lvl1 = new ItemStack(Items.SHULKER_BOX);
        lvl1.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(lvl2)));
        inventory.setItem(0, lvl1);

        // Level 4 is beyond depth limit 3 -> count should return 0 (safe bound)
        int count = ContainerDeepScanner.countItem(inventory, Items.GRAVEL);
        assertThat(count).isEqualTo(0);

        boolean deduct = ContainerDeepScanner.deductMaterial(inventory, Items.GRAVEL, 5);
        assertThat(deduct).isFalse();
    }

    @Test
    @DisplayName("Player Inventory scanning excludes armor and offhand equipment slots")
    void testPlayerInventoryIgnoresArmorAndOffhandSlots() {
        EntityEquipment equipment = new EntityEquipment();
        equipment.set(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN, 1));
        equipment.set(EquipmentSlot.OFFHAND, new ItemStack(Items.COBBLESTONE, 10));

        Inventory playerInv = new Inventory(null, equipment);
        playerInv.setItem(0, new ItemStack(Items.COBBLESTONE, 2));

        // Carved pumpkin worn on head must never be counted or consumed
        assertThat(ContainerDeepScanner.countItem(playerInv, Items.CARVED_PUMPKIN)).isEqualTo(0);
        assertThat(ContainerDeepScanner.deductMaterial(playerInv, Items.CARVED_PUMPKIN, 1)).isFalse();
        assertThat(equipment.get(EquipmentSlot.HEAD).is(Items.CARVED_PUMPKIN)).isTrue();
        assertThat(equipment.get(EquipmentSlot.HEAD).getCount()).isEqualTo(1);

        // Offhand cobblestone must never be counted or consumed
        assertThat(ContainerDeepScanner.countItem(playerInv, Items.COBBLESTONE)).isEqualTo(2);
        assertThat(ContainerDeepScanner.deductMaterial(playerInv, Items.COBBLESTONE, 5)).isFalse();
        assertThat(ContainerDeepScanner.deductMaterial(playerInv, Items.COBBLESTONE, 2)).isTrue();
        assertThat(playerInv.getItem(0).isEmpty()).isTrue();
        assertThat(equipment.get(EquipmentSlot.OFFHAND).getCount()).isEqualTo(10);

        // Offhand nested container must also be ignored
        ItemStack offhandShulker = new ItemStack(Items.SHULKER_BOX);
        offhandShulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIRT, 16))));
        equipment.set(EquipmentSlot.OFFHAND, offhandShulker);
        assertThat(ContainerDeepScanner.countItem(playerInv, Items.DIRT)).isEqualTo(0);

        // Offhand tool must also be ignored by ToolRequirementResolver
        ItemStack offhandShovel = new ItemStack(Items.IRON_SHOVEL);
        offhandShovel.set(DataComponents.MAX_DAMAGE, 250);
        offhandShovel.set(DataComponents.DAMAGE, 0);
        equipment.set(EquipmentSlot.OFFHAND, offhandShovel);
        assertThat(ToolRequirementResolver.findMatchingTool(playerInv, ItemTags.SHOVELS)).isEqualTo(-1);
        assertThat(ToolRequirementResolver.countTools(playerInv, ItemTags.SHOVELS)).isEqualTo(0);
    }

    @Test
    @DisplayName("Stacked containers (count > 1) are safely skipped to prevent item duplication or corruption")
    void testStackedContainerSkipped() {
        SimpleContainer inventory = new SimpleContainer(9);
        ItemStack stackedShulkers = new ItemStack(Items.SHULKER_BOX, 2);
        stackedShulkers.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.COBBLESTONE, 32))));
        inventory.setItem(0, stackedShulkers);

        assertThat(ContainerDeepScanner.countItem(inventory, Items.COBBLESTONE)).isEqualTo(0);
        assertThat(ContainerDeepScanner.deductMaterial(inventory, Items.COBBLESTONE, 1)).isFalse();
    }

    @Test
    @DisplayName("Modded containers with more than 27 slots preserve all slots beyond index 26 on deduction")
    void testModdedLargeContainerPreservesAllSlots() {
        SimpleContainer inventory = new SimpleContainer(9);
        java.util.List<ItemStack> largeSlots = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            largeSlots.add(i == 0 ? new ItemStack(Items.COBBLESTONE, 10)
                    : (i == 35 ? new ItemStack(Items.DIAMOND, 5) : ItemStack.EMPTY));
        }

        ItemStack backpack = new ItemStack(Items.SHULKER_BOX);
        backpack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(largeSlots));
        inventory.setItem(0, backpack);

        assertThat(ContainerDeepScanner.deductMaterial(inventory, Items.COBBLESTONE, 4)).isTrue();
        assertThat(ContainerDeepScanner.countItem(inventory, Items.COBBLESTONE)).isEqualTo(6);
        assertThat(ContainerDeepScanner.countItem(inventory, Items.DIAMOND)).isEqualTo(5);
    }

    @Test
    @DisplayName("Vanilla ItemStacks with default empty LORE and ENCHANTMENTS components are eligible, while non-empty lore is protected")
    void testDefaultEmptyLoreAndEnchantmentsAccepted() {
        SimpleContainer inventory = new SimpleContainer(9);

        // Simulate real Minecraft COMMON_ITEM_COMPONENTS: every vanilla item carries EMPTY lore & EMPTY enchantments
        ItemStack vanillaCobble = new ItemStack(Items.COBBLESTONE, 32);
        vanillaCobble.set(DataComponents.LORE, net.minecraft.world.item.component.ItemLore.EMPTY);
        vanillaCobble.set(DataComponents.ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        inventory.setItem(0, vanillaCobble);

        // Item with actual non-empty lore must still be protected
        ItemStack loreCobble = new ItemStack(Items.COBBLESTONE, 16);
        loreCobble.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.literal("Relic"))));
        inventory.setItem(1, loreCobble);

        assertThat(ContainerDeepScanner.isEligibleBuildingMaterial(vanillaCobble, Items.COBBLESTONE)).isTrue();
        assertThat(ContainerDeepScanner.isEligibleBuildingMaterial(loreCobble, Items.COBBLESTONE)).isFalse();
        assertThat(ContainerDeepScanner.countItem(inventory, Items.COBBLESTONE)).isEqualTo(32);
        assertThat(ContainerDeepScanner.deductMaterial(inventory, Items.COBBLESTONE, 12)).isTrue();
        assertThat(ContainerDeepScanner.countItem(inventory, Items.COBBLESTONE)).isEqualTo(20);
        assertThat(inventory.getItem(1).getCount()).isEqualTo(16);
    }
}
