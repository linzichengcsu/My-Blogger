package csulzc.My_Personal_Blogger.api.dto.social;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 单条私信（内存会话与同步快照共用）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PrivateMessageDTO {

    private String id;

    private Long senderId;

    private String senderName;

    private String content;

    private Instant sentAt;

    /** 是否由当前查看者发送 */
    private boolean mine;
}
