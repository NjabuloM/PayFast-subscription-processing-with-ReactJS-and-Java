package dev.njabulo.spaza.shop.web.dto;

import dev.njabulo.spaza.shop.common.SubscriptionStatus;

/** Public status only. Customer details and PayFast tokens stay on the server. */
public record SubscriptionStatusResponse(SubscriptionStatus status) {
}
