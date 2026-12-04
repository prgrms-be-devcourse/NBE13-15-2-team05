package com.team5.auction.chat.service;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.exception.ChatErrorCode;
import com.team5.auction.chat.repository.ChatMessageRepository;
import com.team5.auction.chat.repository.ChatRoomRepository;
import com.team5.auction.common.exception.BusinessException;
import com.team5.auction.trade.exception.TradeErrorCode;
import com.team5.auction.user.domain.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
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
        // 채팅방은 거래당 하나라 tradeId로 찾는다 (R-120)
        ChatRoom room = chatRoomRepository.findByTrade_Id(tradeId)
                .orElseThrow(() -> new BusinessException(TradeErrorCode.TRADE_NOT_FOUND));

        // 거래 당사자가 아니어도 운영자는 읽을 수 있다 (R-121)
        boolean isAdmin = role == Role.ADMIN;
        if (!room.isParticipant(userId) && !isAdmin) {
            throw new BusinessException(ChatErrorCode.CHAT_NOT_PARTICIPANT);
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
        throw new UnsupportedOperationException("미구현");
    }

    @Transactional
    @Override
    public void markAsRead(Long userId, Long tradeId, Long lastMessageId) {
        throw new UnsupportedOperationException("미구현");
    }
}
