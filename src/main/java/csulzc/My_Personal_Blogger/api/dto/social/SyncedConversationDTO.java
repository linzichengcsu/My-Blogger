package csulzc.My_Personal_Blogger.api.dto.social;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 用户主动同步保存的私信记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SyncedConversationDTO {

    private Long peerId;

    private String peerPublicId;

    private String peerUsername;

    private String peerDisplayName;

    private String peerAvatar;

    private int messageCount;

    private Instant lastMessageAt;

    private Instant syncedAt;

    /** 列表接口不返回正文，详情接口才填充 */
    private List<PrivateMessageDTO> messages;
}
