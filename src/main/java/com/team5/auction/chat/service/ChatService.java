package com.team5.auction.chat.service;


import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;

import java.util.List;

public interface ChatService {
    List<ChatRoomResponse> getChats(Long userId);

    ChatMessageListResponse getMessages(Long userId, Long chatId, Long before, int size);

    ChatMessageResponse sendMessage(Long userId, Long chatId, String content);

    void markAsRead(Long userId, Long chatId, Long lastMessageId);
}
