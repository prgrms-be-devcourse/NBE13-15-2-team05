package com.team5.auction.chat.repository;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    long countByRoomAndIdGreaterThanAndSender_IdNot(ChatRoom room, Long lastReadMessageId, Long userId);

    Optional<ChatMessage> findTopByRoomOrderByIdDesc(ChatRoom room);

    // before가 있을 때: id < before 중 최신부터 limit개
    List<ChatMessage> findByRoomAndIdLessThanOrderByIdDesc(ChatRoom room, Long before, Limit limit);

    // before가 없을 때: 최신부터 limit개
    List<ChatMessage> findByRoomOrderByIdDesc(ChatRoom room, Limit limit);
}
