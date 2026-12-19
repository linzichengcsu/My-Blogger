package csulzc.My_Personal_Blogger.api.dto.social;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 与某位用户的实时私信会话。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationDTO {

    private Long peerId;

    private String peerPublicId;

    private String peerUsername;

    private String peerDisplayName;

    private String peerAvatar;

    private List<PrivateMessageDTO> messages;

    /** 双方是否存在关注关系（任一方向） */
    private boolean connected;

    /** 当前用户此刻能否继续发送 */
    private boolean canSend;

    /** 不能发送时的原因（供前端展示） */
    private String limitReason;

    private Instant lastMessageAt;
}
