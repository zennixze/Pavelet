package com.pavelet.economy;

import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import org.apache.commons.lang3.math.Fraction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContainerDepositHelperTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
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

    @Test
    @DisplayName("depositToNestedContainers deposits into existing matching stacks inside Shulker Box")
    void testDepositIntoExistingShulkerSlot() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        NonNullList<ItemStack> shulkerItems = NonNullList.withSize(27, ItemStack.EMPTY);
        shulkerItems.set(0, new ItemStack(Items.COBBLESTONE, 40));
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(shulkerItems));
        inventory.setItem(0, shulker);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 20);
        assertThat(deposited).isEqualTo(20);

        ItemContainerContents contents = inventory.getItem(0).get(DataComponents.CONTAINER);
        assertThat(contents).isNotNull();
        NonNullList<ItemStack> updated = NonNullList.withSize(27, ItemStack.EMPTY);
        contents.copyInto(updated);
        assertThat(updated.get(0).getCount()).isEqualTo(60);
    }

    @Test
    @DisplayName("depositToNestedContainers fills empty slots inside Shulker Box when existing stack is full")
    void testDepositIntoEmptyShulkerSlot() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        NonNullList<ItemStack> shulkerItems = NonNullList.withSize(27, ItemStack.EMPTY);
        shulkerItems.set(0, new ItemStack(Items.COBBLESTONE, 64));
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(shulkerItems));
        inventory.setItem(0, shulker);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 10);
        assertThat(deposited).isEqualTo(10);

        ItemContainerContents contents = inventory.getItem(0).get(DataComponents.CONTAINER);
        assertThat(contents).isNotNull();
        NonNullList<ItemStack> updated = NonNullList.withSize(27, ItemStack.EMPTY);
        contents.copyInto(updated);
        assertThat(updated.get(0).getCount()).isEqualTo(64);
        assertThat(updated.get(1).getCount()).isEqualTo(10);
        assertThat(updated.get(1).getItem()).isEqualTo(Items.COBBLESTONE);
    }

    @Test
    @DisplayName("depositToNestedContainers preserves custom name on Shulker Box")
    void testPreservesCustomNameOnShulkerBox() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CUSTOM_NAME, Component.literal("My Road Materials"));
        NonNullList<ItemStack> shulkerItems = NonNullList.withSize(27, ItemStack.EMPTY);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(shulkerItems));
        inventory.setItem(0, shulker);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.DIRT, 30);
        assertThat(deposited).isEqualTo(30);

        ItemStack updatedShulker = inventory.getItem(0);
        assertThat(updatedShulker.get(DataComponents.CUSTOM_NAME)).isEqualTo(Component.literal("My Road Materials"));
    }

    @Test
    @DisplayName("depositToNestedContainers returns 0 if container has no shulkers or bundles")
    void testNoNestedContainersReturnsZero() {
        SimpleContainer inventory = new SimpleContainer(9);
        inventory.setItem(0, new ItemStack(Items.DIRT, 10));

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.DIRT, 20);
        assertThat(deposited).isEqualTo(0);
    }

    @Test
    @DisplayName("depositToNestedContainers handles null and invalid inputs gracefully")
    void testNullInputs() {
        assertThat(ContainerDepositHelper.depositToNestedContainers(null, Items.DIRT, 10)).isEqualTo(0);
        assertThat(ContainerDepositHelper.depositToNestedContainers(new SimpleContainer(9), null, 10)).isEqualTo(0);
        assertThat(ContainerDepositHelper.depositToNestedContainers(new SimpleContainer(9), Items.AIR, 10)).isEqualTo(0);
        assertThat(ContainerDepositHelper.depositToNestedContainers(new SimpleContainer(9), Items.DIRT, 0)).isEqualTo(0);
    }

    @Test
    @DisplayName("depositToNestedContainers clamps deposit to 64-item total bundle capacity for existing item")
    void testBundleCapacityClampingExistingItem() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.COBBLESTONE),
                        50,
                        DataComponentPatch.EMPTY
                )
        )));
        inventory.setItem(0, bundle);

        // Attempting to deposit 30 cobblestone into a bundle with 50 items should deposit exactly 14
        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 30);
        assertThat(deposited).isEqualTo(14);

        BundleContents updated = inventory.getItem(0).get(DataComponents.BUNDLE_CONTENTS);
        assertThat(updated).isNotNull();
        var template = updated.items().iterator().next();
        assertThat(template.item().value()).isEqualTo(Items.COBBLESTONE);
        assertThat(template.count()).isEqualTo(64);
    }

    @Test
    @DisplayName("depositToNestedContainers clamps deposit to 64-item total bundle capacity for new item")
    void testBundleCapacityClampingNewItem() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.GRAVEL),
                        50,
                        DataComponentPatch.EMPTY
                )
        )));
        inventory.setItem(0, bundle);

        // Attempting to deposit 30 cobblestone into a bundle with 50 gravel should deposit exactly 14
        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 30);
        assertThat(deposited).isEqualTo(14);

        BundleContents updated = inventory.getItem(0).get(DataComponents.BUNDLE_CONTENTS);
        assertThat(updated).isNotNull();
        List<ItemStackTemplate> templates = new ArrayList<>();
        updated.items().forEach(templates::add);
        assertThat(templates).hasSize(2);
        assertThat(templates.get(0).item().value()).isEqualTo(Items.GRAVEL);
        assertThat(templates.get(0).count()).isEqualTo(50);
        assertThat(templates.get(1).item().value()).isEqualTo(Items.COBBLESTONE);
        assertThat(templates.get(1).count()).isEqualTo(14);
    }

    @Test
    @DisplayName("depositToNestedContainers returns 0 when bundle is already at full 64-item capacity")
    void testBundleCapacityFullReturnsZero() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.COBBLESTONE),
                        64,
                        DataComponentPatch.EMPTY
                )
        )));
        inventory.setItem(0, bundle);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 10);
        assertThat(deposited).isEqualTo(0);
    }

    @Test
    @DisplayName("depositToNestedContainers recursively deposits into nested Bundle inside Shulker Box")
    void testDepositIntoNestedBundleInsideShulker() {
        SimpleContainer inventory = new SimpleContainer(9);

        // Nested Bundle containing 40 Gravel
        ItemStack nestedBundle = new ItemStack(Items.BUNDLE);
        nestedBundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.GRAVEL),
                        40,
                        DataComponentPatch.EMPTY
                )
        )));

        // Shulker box containing the Bundle in slot 0 and dirt in slot 1
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        NonNullList<ItemStack> shulkerItems = NonNullList.withSize(27, ItemStack.EMPTY);
        shulkerItems.set(0, nestedBundle);
        shulkerItems.set(1, new ItemStack(Items.DIRT, 64));
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(shulkerItems));
        inventory.setItem(0, shulker);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.GRAVEL, 20);
        assertThat(deposited).isEqualTo(20);

        ItemContainerContents shulkerContents = inventory.getItem(0).get(DataComponents.CONTAINER);
        assertThat(shulkerContents).isNotNull();
        NonNullList<ItemStack> updatedShulkerItems = NonNullList.withSize(27, ItemStack.EMPTY);
        shulkerContents.copyInto(updatedShulkerItems);

        ItemStack updatedBundle = updatedShulkerItems.get(0);
        assertThat(updatedBundle.getItem()).isEqualTo(Items.BUNDLE);
        BundleContents bundleContents = updatedBundle.get(DataComponents.BUNDLE_CONTENTS);
        assertThat(bundleContents).isNotNull();
        var template = bundleContents.items().iterator().next();
        assertThat(template.item().value()).isEqualTo(Items.GRAVEL);
        assertThat(template.count()).isEqualTo(60);
    }

    @Test
    @DisplayName("depositToNestedContainers enforces vanilla Bundle weight for 16-stackable items")
    void testBundleRespectsWeightForStack16Items() {
        Holder.Reference<Item> signHolder = Items.OAK_SIGN.builtInRegistryHolder();
        DataComponentMap prevSignComponents = signHolder.components();
        try {
            signHolder.bindComponents(DataComponentMap.builder()
                    .set(DataComponents.MAX_STACK_SIZE, 16)
                    .build());

            SimpleContainer inventory = new SimpleContainer(9);
            ItemStack bundle = new ItemStack(Items.BUNDLE);
            bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                    new ItemStackTemplate(
                            BuiltInRegistries.ITEM.wrapAsHolder(Items.OAK_SIGN),
                            10,
                            DataComponentPatch.EMPTY
                    )
            )));
            inventory.setItem(0, bundle);

            // 10 signs = 10/16 weight (40/64); only 6 more signs (6/16) can fit
            int depositedSigns = ContainerDepositHelper.depositToNestedContainers(inventory, Items.OAK_SIGN, 10);
            assertThat(depositedSigns).isEqualTo(6);

            BundleContents updated = inventory.getItem(0).get(DataComponents.BUNDLE_CONTENTS);
            assertThat(updated).isNotNull();
            assertThat(updated.weight().result()).contains(Fraction.ONE);
            assertThat(updated.items().get(0).count()).isEqualTo(16);

            // Second case: 10 signs (40/64) + cobblestone (1/64 each) -> only 24 cobble fit
            ItemStack mixedBundle = new ItemStack(Items.BUNDLE);
            mixedBundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                    new ItemStackTemplate(
                            BuiltInRegistries.ITEM.wrapAsHolder(Items.OAK_SIGN),
                            10,
                            DataComponentPatch.EMPTY
                    )
            )));
            inventory.setItem(0, mixedBundle);

            int depositedCobble = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 40);
            assertThat(depositedCobble).isEqualTo(24);
            BundleContents mixedUpdated = inventory.getItem(0).get(DataComponents.BUNDLE_CONTENTS);
            assertThat(mixedUpdated).isNotNull();
            assertThat(mixedUpdated.weight().result()).contains(Fraction.ONE);
        } finally {
            signHolder.bindComponents(prevSignComponents);
        }
    }

    @Test
    @DisplayName("depositToNestedContainers does not overstuff a Bundle filled by a 1-stackable item")
    void testBundleRespectsWeightForUnstackableItem() {
        Holder.Reference<Item> swordHolder = Items.DIAMOND_SWORD.builtInRegistryHolder();
        DataComponentMap prevSwordComponents = swordHolder.components();
        try {
            swordHolder.bindComponents(DataComponentMap.builder()
                    .set(DataComponents.MAX_STACK_SIZE, 1)
                    .build());

            SimpleContainer inventory = new SimpleContainer(9);
            ItemStack bundle = new ItemStack(Items.BUNDLE);
            bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                    new ItemStackTemplate(
                            BuiltInRegistries.ITEM.wrapAsHolder(Items.DIAMOND_SWORD),
                            1,
                            DataComponentPatch.EMPTY
                    )
            )));
            inventory.setItem(0, bundle);

            int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 10);
            assertThat(deposited).isEqualTo(0);
        } finally {
            swordHolder.bindComponents(prevSwordComponents);
        }
    }

    @Test
    @DisplayName("depositToNestedContainers does not merge plain refund into custom-named Bundle entry")
    void testBundleDoesNotMergePlainRefundIntoCustomNamedEntry() {
        SimpleContainer inventory = new SimpleContainer(9);
        DataComponentPatch namedPatch = DataComponentPatch.builder()
                .set(DataComponents.CUSTOM_NAME, Component.literal("Special Rock"))
                .build();

        ItemStack bundle = new ItemStack(Items.BUNDLE);
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.COBBLESTONE),
                        10,
                        namedPatch
                )
        )));
        inventory.setItem(0, bundle);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.COBBLESTONE, 15);
        assertThat(deposited).isEqualTo(15);

        BundleContents updated = inventory.getItem(0).get(DataComponents.BUNDLE_CONTENTS);
        assertThat(updated).isNotNull();
        List<ItemStackTemplate> templates = updated.items();
        assertThat(templates).hasSize(2);
        // Custom-named stack untouched with original count and components
        assertThat(templates.get(0).count()).isEqualTo(10);
        assertThat(templates.get(0).components()).isEqualTo(namedPatch);
        // Plain refund stored separately with empty component patch
        assertThat(templates.get(1).count()).isEqualTo(15);
        assertThat(templates.get(1).components().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("depositToNestedContainers caps nested Bundle deposit by outer Bundle remaining weight")
    void testOuterBundleWeightCapsNestedBundleDeposit() {
        SimpleContainer inventory = new SimpleContainer(9);

        ItemStack innerBundle = new ItemStack(Items.BUNDLE);
        innerBundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.GRAVEL),
                        40,
                        DataComponentPatch.EMPTY
                )
        )));

        // Outer weight = 1/16 (4/64) + 40/64 = 44/64 -> only 20/64 remaining
        ItemStack outerBundle = new ItemStack(Items.BUNDLE);
        outerBundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(
                new ItemStackTemplate(
                        BuiltInRegistries.ITEM.wrapAsHolder(Items.BUNDLE),
                        1,
                        innerBundle.getComponentsPatch()
                )
        )));
        inventory.setItem(0, outerBundle);

        int deposited = ContainerDepositHelper.depositToNestedContainers(inventory, Items.GRAVEL, 30);
        assertThat(deposited).isEqualTo(20);

        BundleContents updatedOuter = inventory.getItem(0).get(DataComponents.BUNDLE_CONTENTS);
        assertThat(updatedOuter).isNotNull();
        assertThat(updatedOuter.weight().result()).contains(Fraction.ONE);
    }

    @Test
    @DisplayName("depositToNestedContainers ignores Shulker Box in player offhand equipment slot")
    void testDepositIgnoresOffhandEquipmentSlot() {
        EntityEquipment equipment = new EntityEquipment();
        ItemStack offhandShulker = new ItemStack(Items.SHULKER_BOX);
        offhandShulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.withSize(27, ItemStack.EMPTY)));
        equipment.set(EquipmentSlot.OFFHAND, offhandShulker);

        Inventory playerInv = new Inventory(null, equipment);
        int deposited = ContainerDepositHelper.depositToNestedContainers(playerInv, Items.COBBLESTONE, 16);
        assertThat(deposited).isEqualTo(0);
    }

    @Test
    @DisplayName("depositToNestedContainers skips stacked containers and preserves modded >27-slot containers")
    void testStackedAndLargeModdedContainerSafety() {
        SimpleContainer stackedInv = new SimpleContainer(9);
        ItemStack stackedShulker = new ItemStack(Items.SHULKER_BOX, 2);
        stackedShulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.withSize(27, ItemStack.EMPTY)));
        stackedInv.setItem(0, stackedShulker);
        assertThat(ContainerDepositHelper.depositToNestedContainers(stackedInv, Items.COBBLESTONE, 10)).isEqualTo(0);

        SimpleContainer largeInv = new SimpleContainer(9);
        List<ItemStack> largeSlots = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            largeSlots.add(i == 35 ? new ItemStack(Items.EMERALD, 3) : ItemStack.EMPTY);
        }
        ItemStack largeContainer = new ItemStack(Items.SHULKER_BOX);
        largeContainer.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(largeSlots));
        largeInv.setItem(0, largeContainer);

        assertThat(ContainerDepositHelper.depositToNestedContainers(largeInv, Items.COBBLESTONE, 12)).isEqualTo(12);
        assertThat(ContainerDeepScanner.countItem(largeInv, Items.COBBLESTONE)).isEqualTo(12);
        assertThat(ContainerDeepScanner.countItem(largeInv, Items.EMERALD)).isEqualTo(3);
    }
}
