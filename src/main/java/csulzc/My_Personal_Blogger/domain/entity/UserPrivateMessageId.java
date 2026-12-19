package csulzc.My_Personal_Blogger.domain.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 私信记录联合主键：发信者 ID + 收信者 ID。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserPrivateMessageId implements Serializable {

    private Long senderId;

    private Long receiverId;
}
