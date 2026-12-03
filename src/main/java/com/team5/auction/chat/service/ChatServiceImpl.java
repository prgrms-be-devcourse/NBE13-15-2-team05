package com.team5.auction.chat.service;

import com.team5.auction.chat.domain.ChatMessage;
import com.team5.auction.chat.domain.ChatRoom;
import com.team5.auction.chat.dto.ChatMessageListResponse;
import com.team5.auction.chat.dto.ChatMessageResponse;
import com.team5.auction.chat.dto.ChatRoomResponse;
import com.team5.auction.chat.repository.ChatMessageRepository;
import com.team5.auction.chat.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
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
    public ChatMessageListResponse getMessages(Long userId, Long tradeId, Long before, int size) {
        throw new UnsupportedOperationException("미구현");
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
