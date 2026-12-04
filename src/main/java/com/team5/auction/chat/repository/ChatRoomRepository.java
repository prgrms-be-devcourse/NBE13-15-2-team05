package com.team5.auction.chat.repository;


import com.team5.auction.chat.domain.ChatRoom;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    @EntityGraph(attributePaths = {"trade", "trade.auction", "trade.buyer", "trade.seller"})
    List<ChatRoom> findByTrade_Buyer_IdOrTrade_Seller_IdOrderByIdDesc(Long buyerId, Long sellerId);

    default List<ChatRoom> findAllByParticipant(Long userId) {
        return findByTrade_Buyer_IdOrTrade_Seller_IdOrderByIdDesc(userId, userId);
    }

    Optional<ChatRoom> findByTrade_Id(Long tradeId);
}
