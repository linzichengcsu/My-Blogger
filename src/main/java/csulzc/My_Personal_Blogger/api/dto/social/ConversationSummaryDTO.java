package csulzc.My_Personal_Blogger.api.dto.social;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 私信会话列表摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationSummaryDTO {

    private Long peerId;

    private String peerPublicId;

    private String peerUsername;

    private String peerDisplayName;

    private String peerAvatar;

    private String lastMessage;

    private Instant lastMessageAt;

    private boolean connected;

    private boolean canSend;
}
