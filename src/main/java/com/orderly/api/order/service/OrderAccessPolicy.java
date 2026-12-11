package com.orderly.api.order.service;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.security.OrderlyUserPrincipal;
import com.orderly.api.order.entity.Order;
import com.orderly.api.user.entity.UserRole;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OrderAccessPolicy {

    public boolean canAccess(OrderlyUserPrincipal principal, Order order) {
        if (principal.getRole() == UserRole.ADMIN) {
            return true;
        }
        UUID ownerId = order.getClientId() != null
                ? order.getClientId()
                : (order.getClient() != null ? order.getClient().getId() : null);
        return principal.getId().equals(ownerId);
    }

    public void assertCanView(OrderlyUserPrincipal principal, Order order) {
        if (!canAccess(principal, order)) {
            throw ApiException.forbidden("You do not have permission to view this order.");
        }
    }

    public void assertCanCancel(OrderlyUserPrincipal principal, Order order) {
        if (!canAccess(principal, order)) {
            throw ApiException.forbidden("You do not have permission to cancel this order.");
        }
    }
}
