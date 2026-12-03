package com.team5.auction.chat.dto;

import jakarta.validation.constraints.NotNull;

public record ChatReadRequest(
        @NotNull
        Long lastMessageId) {
}
