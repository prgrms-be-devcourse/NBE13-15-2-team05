package com.team5.auction.chat.repository;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    long countByRoomAndIdGreaterThanAndSender_IdNot(ChatRoom room, Long lastReadMessageId, Long userId);

    Optional<ChatMessage> findTopByRoomOrderByIdDesc(ChatRoom room);
}
