package com.team5.auction.chat.controller;

import com.team5.auction.chat.dto.ChatMessageRequest;
import com.team5.auction.chat.dto.ChatReadRequest;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.service.ChatService;
import com.team5.auction.common.response.ApiResponse;
import com.team5.auction.common.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.testcontainers.shaded.org.checkerframework.checker.units.qual.min;

import java.util.List;


@Tag(name = "채팅")
@RestController
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @Operation(summary = "내 채팅방 목록 조회", description = "로그인 사용자의 채팅방 목록과 안 읽은 메시지 개수를 반환합니다.")
    @GetMapping("/api/chats")
    public ApiResponse<List<ChatRoomResponse>> getChats(
            @AuthenticationPrincipal LoginUser user
    ) {
        return ApiResponse.ok(chatService.getChats(user.id()));
    }

    @Operation(summary = "채팅 메시지 조회", description = "거래 당사자, ADMIN만 조회 가능. before(메시지 id) 커서 기반으로 size개씩 오래된 순 반환합니다. (R-121)")
    @GetMapping("/api/trades/{id}/chat/messages")
    public ApiResponse<ChatMessageListResponse> getMessages(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "30") @Min(1) @Max(100) int size
    ) {
        return ApiResponse.ok(chatService.getMessages(user.id(), user.role(), id, before, size));
    }

    @Operation(summary = "채팅 메시지 보내기", description = "거래 당사자만 전송 가능. 확정·취소된 거래는 전송 불가, 빈 메시지·1,000자 초과 불가. (R-121~R-123)")
    @PostMapping("/api/trades/{id}/chat/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ChatMessageResponse> sendMessage(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @Valid @RequestBody ChatMessageRequest request
    ) {
        return ApiResponse.ok(chatService.sendMessage(user.id(), id, request.content()));
    }

    @Operation(summary = "채팅 읽음 처리", description = "거래 당사자만 가능. lastMessageId까지 읽음 위치를 갱신합니다.")
    @PatchMapping("/api/trades/{id}/chat/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readMessages(
            @AuthenticationPrincipal LoginUser user,
            @PathVariable Long id,
            @Valid @RequestBody ChatReadRequest request
    ) {
        chatService.markAsRead(user.id(), id, request.lastMessageId());
    }
}
