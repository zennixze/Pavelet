package com.pavelet.data.tag;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Common and mod-specific tag keys for Pavelet.
 */
public final class PaveletTags {

    private PaveletTags() {
        // Utility class
    }

    public static final TagKey<Block> WHITELISTED_SOILS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("pavelet", "whitelisted_soils"));
    public static final TagKey<Block> REPLACEABLE_FOLIAGE = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("pavelet", "replaceable_foliage"));

    public static final TagKey<Block> C_SOILS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "soils"));
    public static final TagKey<Block> C_SANDS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "sands"));
    public static final TagKey<Block> C_GRAVELS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "gravels"));
    public static final TagKey<Block> C_STONES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("c", "stones"));
}
