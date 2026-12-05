package com.team5.auction.chat.dto;


import com.team5.auction.chat.domain.ChatMessage;

import java.time.LocalDateTime;

/** 채팅 메시지 하나. 수정·삭제가 없어 보낸 내용 그대로 보여준다 (R-123) */
public record ChatMessageResponse(
        /** 메시지 id. 이전 메시지 커서(before)와 읽음 위치에 쓴다 */
        Long id,
        Long senderId,
        /** 내가 보낸 메시지인지. 화면에서 말풍선 좌우를 나누는 데 쓴다 */
        boolean mine,
        String content,
        LocalDateTime sentAt
) {
    /** viewerId는 mine을 판단하는 데 쓴다 */
    public static ChatMessageResponse of (ChatMessage message, Long viewerId) {
        Long senderId = message.getSender().getId();

        return new ChatMessageResponse(
                message.getId(),
                senderId,
                senderId.equals(viewerId),
                message.getContent(),
                message.getCreatedAt()  // 메시지가 저장된 시각 = 보낸 시각
        );
    }
}
