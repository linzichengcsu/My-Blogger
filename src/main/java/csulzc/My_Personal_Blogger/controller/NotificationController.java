package csulzc.My_Personal_Blogger.controller;

import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.notification.NotificationCountDTO;
import csulzc.My_Personal_Blogger.api.dto.notification.NotificationDTO;
import csulzc.My_Personal_Blogger.api.response.Result;
import csulzc.My_Personal_Blogger.security.CurrentUserResolver;
import csulzc.My_Personal_Blogger.service.business.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
@Tag(name = "站内通知", description = "通知列表、未读数、标记已读")
public class NotificationController {

    private final NotificationService notificationService;
    private final CurrentUserResolver currentUserResolver;

    @GetMapping
    @Operation(summary = "获取我的通知列表", description = "按创建时间倒序，需要登录")
    public ResponseEntity<Result<PageResponseDTO<NotificationDTO>>> listNotifications(
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "页码不能为负数") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页大小必须在1-100之间")
            @Max(value = 100, message = "每页大小必须在1-100之间") int size) {
        return ResponseEntity.ok(Result.success(notificationService.listNotifications(
                currentUserResolver.requireCurrentUser(), page, size)));
    }

    @GetMapping("/count")
    @Operation(summary = "获取未读数量 + 总数", description = "头部铃铛红点使用")
    public ResponseEntity<Result<NotificationCountDTO>> getCounts() {
        return ResponseEntity.ok(Result.success(
                notificationService.getCounts(currentUserResolver.requireCurrentUser())));
    }

    @PostMapping("/{id}/read")
    @Operation(summary = "标记单条已读")
    public ResponseEntity<Result<Void>> markAsRead(@PathVariable @Positive(message = "通知ID无效") Long id) {
        notificationService.markAsRead(currentUserResolver.requireCurrentUser(), id);
        return ResponseEntity.ok(Result.success(null, "已标记为已读"));
    }

    @PostMapping("/read-batch")
    @Operation(summary = "批量标记已读", description = "请求体 {\"ids\": [1,2,3]}")
    public ResponseEntity<Result<Integer>> batchMarkAsRead(@RequestBody Map<String, List<Long>> body) {
        List<Long> ids = body.get("ids");
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("ids 不能为空");
        }
        return ResponseEntity.ok(Result.success(
                notificationService.batchMarkAsRead(
                        currentUserResolver.requireCurrentUser(), ids), "批量标记成功"));
    }

    @PostMapping("/read-all")
    @Operation(summary = "全部标记为已读")
    public ResponseEntity<Result<Integer>> markAllAsRead() {
        return ResponseEntity.ok(Result.success(
                notificationService.markAllAsRead(currentUserResolver.requireCurrentUser()), "全部标记为已读"));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除单条通知")
    public ResponseEntity<Result<Void>> deleteNotification(@PathVariable @Positive(message = "通知ID无效") Long id) {
        notificationService.deleteNotification(currentUserResolver.requireCurrentUser(), id);
        return ResponseEntity.ok(Result.success(null, "删除成功"));
    }
}
