package com.pavelet.server.history;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Encapsulates an atomic set of block modifications for a single path construction operation.
 */
public record PathChangeSet(
        UUID playerId,
        ResourceKey<Level> dimension,
        List<BlockChangeSnapshot> changes,
        long timestamp
) {

    public PathChangeSet {
        Objects.requireNonNull(playerId, "playerId must not be null");
        Objects.requireNonNull(dimension, "dimension must not be null");
        changes = changes != null ? Collections.unmodifiableList(List.copyOf(changes)) : Collections.emptyList();
    }

    public int size() {
        return changes.size();
    }

    public boolean isEmpty() {
        return changes.isEmpty();
    }
}
