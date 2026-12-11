package com.orderly.api.order.dto;

import com.orderly.api.user.entity.Client;
import java.util.UUID;

public record OrderClientSummary(
        UUID id,
        String fullName,
        String email
) {
    public static OrderClientSummary from(UUID clientId, Client client) {
        if (client == null) {
            return new OrderClientSummary(clientId, "Deleted client", null);
        }
        return new OrderClientSummary(client.getId(), client.getFullName(), client.getEmail());
    }
}
