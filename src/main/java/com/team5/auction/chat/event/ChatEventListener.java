package com.team5.auction.chat.event;

import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.repository.ChatRoomRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.common.stream.UserStreamSender;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.event.TradeCreatedEvent;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.repository.TradeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 채팅 이벤트 리스너 (계약서 9.7)
 * - 메시지 저장이 커밋되면 상대에게 실시간으로 보낸다
 * - 거래가 만들어지면 그 거래의 채팅방을 만든다
 */
@Component
@RequiredArgsConstructor
public class ChatEventListener {

    /** SSE 이벤트 이름. "connected", "notification"은 알림 스트림이 쓰므로 피한다 */
    static final String CHAT = "chat";

    private final UserStreamSender userStreamSender;
    private final TradeRepository tradeRepository;
    private final ChatRoomRepository chatRoomRepository;

    /**
     * 메시지 저장이 커밋된 뒤 상대에게 알림 스트림으로 보낸다 (R-125)
     * 커밋 전에 보내면 롤백된 메시지가 상대 화면에 뜰 수 있다.
     * DB를 건드리지 않아 새 트랜잭션은 필요 없다. 상대가 접속해 있지 않으면 아무것도 하지 않는다
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onChatMessageSent(ChatMessageSentEvent event) {
        userStreamSender.send(event.receiverId(), CHAT, event.message());
    }

    /**
     * 거래가 커밋된 뒤 채팅방을 만든다. trade가 chat을 직접 부르지 않도록 이벤트로 받는다 (계약서 9.7)
     * 원래 트랜잭션이 끝난 뒤라 저장하려면 새 트랜잭션이 필요하다 (계약서 6.2)
     * 여기서 실패해도 거래는 그대로이고, 첫 조회·전송 때 지연 생성이 메운다
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void onTradeCreated(TradeCreatedEvent event) {
        // 지연 생성으로 방이 먼저 생겼으면 건너뛴다. trade_id가 unique라 다시 저장하면 오류가 난다
        if (chatRoomRepository.findByTrade_Id(event.tradeId()).isPresent()) {
            return;
        }

        Trade trade = tradeRepository.findById(event.tradeId())
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));
        chatRoomRepository.save(ChatRoom.create(trade));
    }
}
