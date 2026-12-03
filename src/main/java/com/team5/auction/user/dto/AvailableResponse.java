package com.team5.auction.user.dto;

public record AvailableResponse(
        boolean available
) {
    public static AvailableResponse of(boolean available){
        return new AvailableResponse(available);
    }
}
