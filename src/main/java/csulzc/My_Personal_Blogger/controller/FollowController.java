package csulzc.My_Personal_Blogger.controller;

import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.social.FollowStatusDTO;
import csulzc.My_Personal_Blogger.api.dto.social.FollowUserDTO;
import csulzc.My_Personal_Blogger.api.response.Result;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import csulzc.My_Personal_Blogger.security.CurrentUserResolver;
import csulzc.My_Personal_Blogger.service.business.FollowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户关注关系接口：关注 / 取关、关系状态、关注与粉丝列表。
 */
@RestController
@RequestMapping("/api/users")
@Tag(name = "用户关注", description = "关注、取消关注、关注与粉丝列表")
@RequiredArgsConstructor
public class FollowController {

    private final FollowService followService;

    private final CurrentUserResolver currentUserResolver;

    @PostMapping("/{userId}/follow")
    @Operation(summary = "关注用户", description = "关注指定用户，重复关注幂等")
    public ResponseEntity<Result<FollowStatusDTO>> follow(
            @PathVariable @Positive(message = "用户ID无效") Long userId) {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        FollowStatusDTO status = followService.follow(currentUser.id(), userId);
        return ResponseEntity.ok(Result.success(status, "关注成功"));
    }

    @DeleteMapping("/{userId}/follow")
    @Operation(summary = "取消关注", description = "取消关注指定用户，重复取关幂等")
    public ResponseEntity<Result<FollowStatusDTO>> unfollow(
            @PathVariable @Positive(message = "用户ID无效") Long userId) {
        CurrentUser currentUser = currentUserResolver.requireCurrentUser();
        FollowStatusDTO status = followService.unfollow(currentUser.id(), userId);
        return ResponseEntity.ok(Result.success(status, "已取消关注"));
    }

    @GetMapping("/{userId}/follow-status")
    @Operation(summary = "获取关注状态", description = "返回当前用户与目标用户的关注关系及双方计数")
    public ResponseEntity<Result<FollowStatusDTO>> getFollowStatus(
            @PathVariable @Positive(message = "用户ID无效") Long userId) {
        CurrentUser currentUser = currentUserResolver.currentUserOrNull();
        FollowStatusDTO status = followService.getStatus(
                currentUser == null ? null : currentUser.id(), userId);
        return ResponseEntity.ok(Result.success(status));
    }

    @GetMapping("/{userId}/followers")
    @Operation(summary = "获取粉丝列表", description = "分页获取目标用户的粉丝（按关注时间倒序）")
    public ResponseEntity<Result<PageResponseDTO<FollowUserDTO>>> getFollowers(
            @PathVariable @Positive(message = "用户ID无效") Long userId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "页码不能为负数") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页大小必须在1-100之间")
            @Max(value = 100, message = "每页大小必须在1-100之间") int size) {
        CurrentUser currentUser = currentUserResolver.currentUserOrNull();
        PageResponseDTO<FollowUserDTO> result = followService.getFollowers(
                userId, currentUser == null ? null : currentUser.id(), page, size);
        return ResponseEntity.ok(Result.success(result));
    }

    @GetMapping("/{userId}/following")
    @Operation(summary = "获取关注列表", description = "分页获取目标用户关注的人（按关注时间倒序）")
    public ResponseEntity<Result<PageResponseDTO<FollowUserDTO>>> getFollowing(
            @PathVariable @Positive(message = "用户ID无效") Long userId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "页码不能为负数") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页大小必须在1-100之间")
            @Max(value = 100, message = "每页大小必须在1-100之间") int size) {
        CurrentUser currentUser = currentUserResolver.currentUserOrNull();
        PageResponseDTO<FollowUserDTO> result = followService.getFollowing(
                userId, currentUser == null ? null : currentUser.id(), page, size);
        return ResponseEntity.ok(Result.success(result));
    }
}
