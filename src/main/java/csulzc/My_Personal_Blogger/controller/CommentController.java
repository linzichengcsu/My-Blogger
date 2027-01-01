package csulzc.My_Personal_Blogger.controller;

import csulzc.My_Personal_Blogger.api.dto.comment.CommentCreateRequest;
import csulzc.My_Personal_Blogger.api.dto.comment.CommentDTO;
import csulzc.My_Personal_Blogger.api.dto.comment.CommentReplyDTO;
import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.common.BatchIdRequest;
import csulzc.My_Personal_Blogger.api.dto.comment.CommentBatchApprovalRequest;
import csulzc.My_Personal_Blogger.api.response.Result;
import csulzc.My_Personal_Blogger.security.CurrentUserResolver;
import csulzc.My_Personal_Blogger.service.business.CommentService;
import csulzc.My_Personal_Blogger.service.infrastructure.ContentSupervisionService;
import csulzc.My_Personal_Blogger.service.infrastructure.ContentSupervisionService.FieldType;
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

@RestController
@RequestMapping("/api/comments")
@RequiredArgsConstructor
@Tag(name = "评论管理", description = "评论CRUD及回复操作")
public class CommentController {

    private final CommentService commentService;
    private final ContentSupervisionService contentSupervisionService;
    private final CurrentUserResolver currentUserResolver;

    @PostMapping("/article/{articleId}")
    @Operation(summary = "创建评论", description = "需要登录，自动使用当前用户作为评论者")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Result<CommentDTO>> createComment(
            @PathVariable @Positive(message = "文章ID无效") Long articleId,
            @Valid @RequestBody CommentCreateRequest request) {
        contentSupervisionService.assertAllowed(request.getContent(), FieldType.COMMENT);
        CommentDTO comment = commentService.createComment(
                articleId, request, currentUserResolver.requireCurrentUser());
        return ResponseEntity.ok(Result.success(comment, "评论发表成功"));
    }

    @GetMapping("/{commentId}")
    @Operation(summary = "获取评论详情", description = "公开访问")
    public ResponseEntity<Result<CommentDTO>> getCommentById(
            @PathVariable @Positive(message = "评论ID无效") Long commentId) {
        CommentDTO comment = commentService.getCommentById(commentId);
        return ResponseEntity.ok(Result.success(comment));
    }

    @GetMapping("/article/{articleId}")
    @Operation(summary = "获取文章评论列表", description = "公开访问")
    public ResponseEntity<Result<PageResponseDTO<CommentDTO>>> getTopLevelComments(
            @PathVariable @Positive(message = "文章ID无效") Long articleId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "页码不能为负数") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页大小必须在1-100之间")
            @Max(value = 100, message = "每页大小必须在1-100之间") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy) {
        PageResponseDTO<CommentDTO> comments = commentService.getTopLevelComments(articleId, page, size, sortBy);
        return ResponseEntity.ok(Result.success(comments));
    }

    @GetMapping("/{commentId}/replies")
    @Operation(summary = "获取评论回复列表", description = "公开访问")
    public ResponseEntity<Result<PageResponseDTO<CommentReplyDTO>>> getCommentReplies(
            @PathVariable @Positive(message = "评论ID无效") Long commentId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "页码不能为负数") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页大小必须在1-100之间")
            @Max(value = 100, message = "每页大小必须在1-100之间") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy) {
        PageResponseDTO<CommentReplyDTO> replies = commentService.getCommentReplies(commentId, page, size, sortBy);
        return ResponseEntity.ok(Result.success(replies));
    }

    @GetMapping("/user/{userId}")
    @Operation(summary = "获取用户评论列表", description = "公开访问")
    public ResponseEntity<Result<PageResponseDTO<CommentDTO>>> getUserComments(
            @PathVariable @Positive(message = "用户ID无效") Long userId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "页码不能为负数") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页大小必须在1-100之间")
            @Max(value = 100, message = "每页大小必须在1-100之间") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy) {
        PageResponseDTO<CommentDTO> comments = commentService.getUserComments(userId, page, size, sortBy);
        return ResponseEntity.ok(Result.success(comments));
    }

    @DeleteMapping("/{commentId}")
    @Operation(summary = "删除评论", description = "需要登录且为评论作者或管理员")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Result<Void>> deleteComment(
            @PathVariable @Positive(message = "评论ID无效") Long commentId) {
        commentService.deleteComment(commentId, currentUserResolver.requireCurrentUser());
        return ResponseEntity.ok(Result.success(null, "评论删除成功"));
    }

    @GetMapping("/article/{articleId}/count")
    @Operation(summary = "统计文章评论数", description = "公开访问")
    public ResponseEntity<Result<Long>> countCommentsByArticle(
            @PathVariable @Positive(message = "文章ID无效") Long articleId) {
        long count = commentService.countCommentsByArticle(articleId);
        return ResponseEntity.ok(Result.success(count));
    }

    @GetMapping("/user/{userId}/count")
    @Operation(summary = "统计用户评论数", description = "公开访问")
    public ResponseEntity<Result<Long>> countCommentsByUser(
            @PathVariable @Positive(message = "用户ID无效") Long userId) {
        long count = commentService.countCommentsByUser(userId);
        return ResponseEntity.ok(Result.success(count));
    }

    @PostMapping("/batch/delete")
    @Operation(summary = "批量删除评论", description = "需要管理员权限")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Result<Integer>> batchDeleteComments(
            @Valid @RequestBody BatchIdRequest request) {
        int count = commentService.batchDeleteComments(request.getIds());
        return ResponseEntity.ok(Result.success(count, "批量删除成功，共删除 " + count + " 条评论"));
    }

    @PostMapping("/batch/approve")
    @Operation(summary = "批量审核评论", description = "需要管理员权限")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Result<Integer>> batchApproveComments(
            @Valid @RequestBody CommentBatchApprovalRequest request) {
        int count = commentService.batchApproveComments(request.getIds(), request.isApproved());
        String message = request.isApproved() ? "批量审核通过，共 " + count + " 条" : "批量审核不通过，共 " + count + " 条";
        return ResponseEntity.ok(Result.success(count, message));
    }
}
