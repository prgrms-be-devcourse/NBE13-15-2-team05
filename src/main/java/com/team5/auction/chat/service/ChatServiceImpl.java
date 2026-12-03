package com.team5.auction.chat.service;

import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.dto.ChatRoomResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatServiceImpl implements ChatService{

    @Override
    public List<ChatRoomResponse> getChats(Long userId) {
        throw new UnsupportedOperationException("미구현");
    }

    @Override
    public ChatMessageListResponse getMessages(Long userId, Long chatId, Long before, int size) {
        throw new UnsupportedOperationException("미구현");
    }

    @Transactional
    @Override
    public ChatMessageResponse sendMessage(Long userId, Long chatId, String content) {
        throw new UnsupportedOperationException("미구현");
    }

    @Transactional
    @Override
    public void markAsRead(Long userId, Long chatId, Long lastMessageId) {
        throw new UnsupportedOperationException("미구현");
    }
}
