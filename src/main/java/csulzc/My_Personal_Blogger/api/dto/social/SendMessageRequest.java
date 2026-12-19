package csulzc.My_Personal_Blogger.api.dto.social;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 发送私信请求。
 */
@Data
@NoArgsConstructor
public class SendMessageRequest {

    @NotBlank(message = "消息内容不能为空")
    @Size(max = 1000, message = "单条消息不能超过 1000 个字符")
    private String content;
}
