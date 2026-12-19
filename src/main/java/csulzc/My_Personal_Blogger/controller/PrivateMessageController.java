package csulzc.My_Personal_Blogger.controller;

import csulzc.My_Personal_Blogger.api.dto.social.ConversationDTO;
import csulzc.My_Personal_Blogger.api.dto.social.ConversationSummaryDTO;
import csulzc.My_Personal_Blogger.api.dto.social.PrivateMessageDTO;
import csulzc.My_Personal_Blogger.api.dto.social.SendMessageRequest;
import csulzc.My_Personal_Blogger.api.dto.social.SyncedConversationDTO;
import csulzc.My_Personal_Blogger.api.response.Result;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import csulzc.My_Personal_Blogger.security.CurrentUserResolver;
import csulzc.My_Personal_Blogger.service.business.PrivateMessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户私信接口。
 *
 * <p>实时消息只在服务端内存中流转；只有调用「同步私信记录」接口时才会写入数据库。</p>
 */
@RestController
@RequestMapping("/api/messages")
@Tag(name = "用户私信", description = "实时私信、消息同步（知情同意后落库）")
@RequiredArgsConstructor
public class PrivateMessageController {

    private final PrivateMessageService privateMessageService;

    private final CurrentUserResolver currentUserResolver;

    @GetMapping("/conversations")
    @Operation(summary = "我的会话列表", description = "返回当前用户参与的全部实时会话摘要")
    public ResponseEntity<Result<List<ConversationSummaryDTO>>> listConversations() {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        List<ConversationSummaryDTO> conversations = privateMessageService.listConversations(currentUser.id());
        return ResponseEntity.ok(Result.success(conversations));
    }

    @GetMapping("/conversations/{peerUserId}")
    @Operation(summary = "获取私信会话", description = "获取与指定用户的实时会话及当前发送权限")
    public ResponseEntity<Result<ConversationDTO>> getConversation(
            @PathVariable @Positive(message = "用户ID无效") Long peerUserId) {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        ConversationDTO conversation = privateMessageService.getConversation(currentUser.id(), peerUserId);
        return ResponseEntity.ok(Result.success(conversation));
    }

    @PostMapping("/conversations/{peerUserId}")
    @Operation(summary = "发送私信", description = "未互相关注时，对方回复前只能发送 1 条消息")
    public ResponseEntity<Result<PrivateMessageDTO>> sendMessage(
            @PathVariable @Positive(message = "用户ID无效") Long peerUserId,
            @Valid @RequestBody SendMessageRequest request) {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        PrivateMessageDTO message = privateMessageService.send(
                currentUser.id(), peerUserId, request.getContent());
        return ResponseEntity.ok(Result.success(message, "发送成功"));
    }

    @PostMapping("/conversations/{peerUserId}/sync")
    @Operation(summary = "同步私信记录", description = "用户主动确认后，将会话快照保存到数据库（仅本人可见）")
    public ResponseEntity<Result<SyncedConversationDTO>> syncConversation(
            @PathVariable @Positive(message = "用户ID无效") Long peerUserId) {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        SyncedConversationDTO synced = privateMessageService.syncConversation(currentUser.id(), peerUserId);
        return ResponseEntity.ok(Result.success(synced, "私信记录已同步"));
    }

    @GetMapping("/synced")
    @Operation(summary = "已同步的私信记录", description = "列出当前用户主动同步保存的会话记录（不含正文）")
    public ResponseEntity<Result<List<SyncedConversationDTO>>> listSyncedConversations() {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        List<SyncedConversationDTO> records = privateMessageService.listSyncedConversations(currentUser.id());
        return ResponseEntity.ok(Result.success(records));
    }

    @GetMapping("/synced/{peerUserId}")
    @Operation(summary = "查看已同步的私信记录", description = "读取当前用户同步保存的会话正文")
    public ResponseEntity<Result<SyncedConversationDTO>> getSyncedConversation(
            @PathVariable @Positive(message = "用户ID无效") Long peerUserId) {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        SyncedConversationDTO record = privateMessageService.getSyncedConversation(
                currentUser.id(), peerUserId);
        return ResponseEntity.ok(Result.success(record));
    }
}
