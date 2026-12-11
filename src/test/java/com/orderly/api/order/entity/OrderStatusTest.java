package com.orderly.api.order.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class OrderStatusTest {

    @Test
    void fromCodeReturnsMatchingStatus() {
        assertThat(OrderStatus.fromCode(200)).isEqualTo(OrderStatus.PENDING);
        assertThat(OrderStatus.fromCode(300)).isEqualTo(OrderStatus.PAID);
        assertThat(OrderStatus.fromCode(400)).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void fromCodeThrowsOnUnknownCode() {
        assertThatThrownBy(() -> OrderStatus.fromCode(999))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("999");
    }
}
