package com.team5.auction.chat.service;


import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.user.domain.Role;

import java.util.List;

/**
 * 거래 채팅. 담당: 거래 (R-120~R-126)
 * 채팅방은 거래 하나에 하나라 tradeId로 방을 찾는다 (R-120)
 */
public interface ChatService {

    /** 내가 구매자·판매자인 채팅방 목록. 방마다 마지막 메시지와 안 읽은 수를 준다 (R-124) */
    List<ChatRoomResponse> getChats(Long userId);

    /**
     * 메시지 목록을 before보다 이전 것부터 size개 불러온다. before가 null이면 최신부터 (R-125)
     * 거래 당사자와 운영자만 읽을 수 있다 (R-121)
     */
    ChatMessageListResponse getMessages(Long userId, Role role, Long tradeId, Long before, int size);

    /**
     * 메시지를 보낸다. 거래 당사자만, 거래가 PAID·SHIPPED일 때만 보낼 수 있다 (R-121, R-122)
     * 저장이 커밋된 뒤 상대에게 SSE chat 이벤트로 보낸다 (계약서 9.8)
     */
    ChatMessageResponse sendMessage(Long userId, Long tradeId, String content);

    /** lastMessageId까지 읽은 것으로 저장한다. 더 앞의 id로는 되돌리지 않는다 (R-124) */
    void markAsRead(Long userId, Long tradeId, Long lastMessageId);

    /** 거래의 채팅방이 없으면 만든다. 거래 생성 이벤트에서 부른다 (계약서 9.7) */
    void createRoom(Long tradeId);
}
