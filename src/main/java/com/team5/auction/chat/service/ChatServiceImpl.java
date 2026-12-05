package com.team5.auction.chat.service;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.event.ChatMessageSentEvent;
import com.team5.auction.chat.exception.ChatErrorCode;
import com.team5.auction.chat.repository.ChatMessageRepository;
import com.team5.auction.chat.repository.ChatRoomRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.trade.domain.Trade;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.trade.repository.TradeRepository;
import com.team5.auction.user.domain.Role;
import com.team5.auction.user.domain.User;
import com.team5.auction.user.exception.UserErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatServiceImpl implements ChatService{

    private final ChatMessageRepository chatMessageRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final TradeRepository tradeRepository;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Override
    public List<ChatRoomResponse> getChats(Long userId) {
        // 내가 구매자·판매자인 채팅방 (최근 방부터)
        List<ChatRoom> rooms = chatRoomRepository.findAllByParticipant(userId);
        List<ChatRoomResponse> result = new ArrayList<>();

        for (ChatRoom room : rooms) {
            // 목록 미리보기용 마지막 메시지. 대화가 없으면 null
            ChatMessage last = chatMessageRepository.findTopByRoomOrderByIdDesc(room).orElse(null);
            // 내가 마지막으로 읽은 메시지 id. 읽은 적 없으면 0으로 두어 전부 센다
            long lastRead = Optional.ofNullable(room.lastReadMessageIdOf(userId)).orElse(0L);
            // 안 읽은 수: 이 방에서 lastRead 이후 상대가 보낸 메시지 수 (R-124)
            long unread = chatMessageRepository.countByRoomAndIdGreaterThanAndSender_IdNot(room, lastRead, userId);

            // 전송 가능 여부는 거래가 PAID·SHIPPED일 때만 (R-122)
            result.add(ChatRoomResponse.of(room.getTrade(), userId, last, unread, room.isOpen()));
        }

        return result;
    }

    @Override
    public ChatMessageListResponse getMessages(Long userId, Role role, Long tradeId, Long before, int size) {
        // 거래부터 확인한다. 거래가 없으면 TRADE_NOT_FOUND
        Trade trade = tradeRepository.findById(tradeId)
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));

        // 거래 당사자가 아니어도 운영자는 읽을 수 있다 (R-121)
        boolean isAdmin = role == Role.ADMIN;
        if (!trade.isParticipant(userId) && !isAdmin) {
            throw new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT);
        }

        // 방이 아직 없으면(기능 전 거래) 메시지도 없으니 빈 목록. 방은 첫 전송 때 만든다
        ChatRoom room = chatRoomRepository.findByTrade_Id(tradeId).orElse(null);
        if (room == null) {
            return ChatMessageListResponse.of(List.of(), userId, false);
        }

        // 최신순(Desc)으로 size + 1개를 가져온다. 남는 1개는 더 이전 메시지가 있는지 확인하는 용도 (R-125)
        // before가 없으면 가장 최근부터, 있으면 before보다 작은 id부터
        List<ChatMessage> list = new ArrayList<>(before == null
                ? chatMessageRepository.findByRoomOrderByIdDesc(room, Limit.of(size + 1))
                : chatMessageRepository.findByRoomAndIdLessThanOrderByIdDesc(room, before, Limit.of(size + 1)));

        // size보다 많이 왔으면 이전 메시지가 남아 있다. 확인용 1개는 응답에서 뺀다
        boolean hasMore = list.size() > size;
        if (hasMore) list = list.subList(0, size);
        // 화면은 위가 오래된 메시지라 오래된 순으로 뒤집어서 준다
        Collections.reverse(list);

        return ChatMessageListResponse.of(list, userId, hasMore);
    }

    @Transactional
    @Override
    public ChatMessageResponse sendMessage(Long userId, Long tradeId, String content) {
        Trade trade = tradeRepository.findById(tradeId).orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));

        // 거래 당사자만 보낼 수 있다. 운영자도 보낼 수 없다 (R-121)
        if (!trade.isParticipant(userId)) {
            throw new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT);
        }

        // 보낸 사람은 거래에 이미 있는 구매자·판매자를 쓴다. 회원을 따로 조회하지 않는다
        User sender = trade.isBuyer(userId) ? trade.getBuyer() : trade.getSeller();
        // 탈퇴해도 액세스 토큰은 만료 전까지 살아 있어 전송을 여기서 막는다 (R-78)
        if (sender.isWithdrawn()) {
            throw new BusinessException(UserErrorCode.USER_WITHDRAWN);
        }

        // 채팅방이 없으면(기능 전 거래 등) 첫 전송 때 만든다 (계약서 9.7)
        ChatRoom room = chatRoomRepository.findByTrade_Id(tradeId)
                .orElseGet(() -> chatRoomRepository.save(ChatRoom.create(trade)));

        // 거래가 PAID·SHIPPED일 때만 보낼 수 있다 (R-122)
        if (!room.isOpen()) {
            throw new BusinessException(ChatErrorCode.CHAT_CLOSED);
        }

        // 빈 메시지·1,000자 초과는 create에서 CHAT_MESSAGE_INVALID로 막는다 (R-123)
        ChatMessage message = chatMessageRepository.save(ChatMessage.create(room, sender, content));

        Long receiverId = trade.getCounterpart(userId).getId();
        applicationEventPublisher.publishEvent(new ChatMessageSentEvent(
                receiverId, ChatMessageResponse.of(message, receiverId)));

        // 보낸 사람 기준 응답이라 mine은 true
        return ChatMessageResponse.of(message, userId);
    }

    @Transactional
    @Override
    public void markAsRead(Long userId, Long tradeId, Long lastMessageId) {
        Trade trade = tradeRepository.findById(tradeId)
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));

        // 거래 당사자만 읽음 위치를 바꾼다. 운영자가 조회해도 읽음 위치는 그대로다 (R-121)
        if (!trade.isParticipant(userId)) {
            throw new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT);
        }

        // 방이 없으면(기능 전 거래) 읽을 메시지도 없으니 할 일이 없다
        ChatRoom room = chatRoomRepository.findByTrade_Id(tradeId).orElse(null);
        if (room == null) {
            return;
        }

        // 구매자·판매자 중 내 읽음 위치만 갱신한다. 더 앞의 id로는 되돌리지 않는다 (R-124)
        // 트랜잭션 안에서 바꾼 값은 변경 감지로 커밋 때 저장된다
        room.markRead(userId, lastMessageId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Override
    public void createRoom(Long tradeId) {
        if (chatRoomRepository.findByTrade_Id(tradeId).isPresent()) {
            return;
        }
        Trade trade = tradeRepository.findById(tradeId)
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));
        chatRoomRepository.save(ChatRoom.create(trade));
    }
}
