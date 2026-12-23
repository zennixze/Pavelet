package com.pavelet.api;

import com.pavelet.api.event.PaveletBlockEditCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class PaveletBlockEditCallbackTest {

    @BeforeAll
    static void setUp() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private Event<PaveletBlockEditCallback> createIsolatedEvent() {
        return EventFactory.createArrayBacked(
                PaveletBlockEditCallback.class,
                callbacks -> (world, player, pos, newState) -> {
                    for (PaveletBlockEditCallback callback : callbacks) {
                        InteractionResult result = callback.onBlockEdit(world, player, pos, newState);
                        if (result != InteractionResult.PASS) {
                            return result;
                        }
                    }
                    return InteractionResult.PASS;
                }
        );
    }

    @Test
    @DisplayName("PaveletBlockEditCallback returns PASS when no listeners reject or consume")
    void testEventPassesByDefault() {
        Event<PaveletBlockEditCallback> event = createIsolatedEvent();
        BlockPos pos = new BlockPos(10, 64, 10);
        BlockState state = Blocks.DIRT.defaultBlockState();

        InteractionResult result = event.invoker().onBlockEdit(null, null, pos, state);

        assertThat(result).isEqualTo(InteractionResult.PASS);
    }

    @Test
    @DisplayName("PaveletBlockEditCallback aborts and returns FAIL when a listener cancels the edit")
    void testEventCancelsOnFail() {
        Event<PaveletBlockEditCallback> event = createIsolatedEvent();
        AtomicBoolean secondListenerRan = new AtomicBoolean(false);

        event.register((world, player, pos, newState) -> InteractionResult.FAIL);
        event.register((world, player, pos, newState) -> {
            secondListenerRan.set(true);
            return InteractionResult.SUCCESS;
        });

        BlockPos pos = new BlockPos(10, 64, 10);
        BlockState state = Blocks.COBBLESTONE.defaultBlockState();

        InteractionResult result = event.invoker().onBlockEdit(null, null, pos, state);

        assertThat(result).isEqualTo(InteractionResult.FAIL);
        assertThat(secondListenerRan.get()).isFalse();
    }

    @Test
    @DisplayName("PaveletBlockEditCallback passes through listeners until non-PASS is returned")
    void testEventChaining() {
        Event<PaveletBlockEditCallback> event = createIsolatedEvent();
        AtomicInteger counter = new AtomicInteger(0);

        event.register((world, player, pos, newState) -> {
            counter.incrementAndGet();
            return InteractionResult.PASS;
        });
        event.register((world, player, pos, newState) -> {
            counter.incrementAndGet();
            return InteractionResult.SUCCESS;
        });

        BlockPos pos = new BlockPos(0, 70, 0);
        BlockState state = Blocks.STONE.defaultBlockState();

        InteractionResult result = event.invoker().onBlockEdit(null, null, pos, state);

        assertThat(result).isEqualTo(InteractionResult.SUCCESS);
        assertThat(counter.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("Static PaveletBlockEditCallback.EVENT is initialized and not null")
    void testStaticEventNonNull() {
        assertThat(PaveletBlockEditCallback.EVENT).isNotNull();
        assertThat(PaveletBlockEditCallback.EVENT.invoker()).isNotNull();
    }
}
