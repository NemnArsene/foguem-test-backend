package com.orderly.api.order.entity;

import lombok.Getter;

@Getter
public enum OrderStatus {
    PENDING(200),
    PAID(300),
    CANCELLED(400);

    private final int code;

    OrderStatus(int code) {
        this.code = code;
    }

    public static OrderStatus fromCode(int code) {
        for (OrderStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown order status code: " + code);
    }
}
