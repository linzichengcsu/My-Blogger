package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.notification.NotificationCountDTO;
import csulzc.My_Personal_Blogger.api.dto.notification.NotificationDTO;
import csulzc.My_Personal_Blogger.api.dto.user.UserProfileDTO;
import csulzc.My_Personal_Blogger.domain.entity.Notification;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.repository.ArticleRepository;
import csulzc.My_Personal_Blogger.repository.NotificationRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import csulzc.My_Personal_Blogger.security.AuthorizationGuard;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final ArticleRepository articleRepository;
    private final AuthorizationGuard authorizationGuard;

    /**
     * 获取当前登录用户的通知列表（按创建时间倒序）。
     */
    public PageResponseDTO<NotificationDTO> listNotifications(CurrentUser currentUser, int page, int size) {
        User receiver = activeUser(currentUser);
        Pageable pageable = PageRequest.of(page, size);
        Page<Notification> notificationPage =
                notificationRepository.findByReceiverOrderByCreatedAtDesc(receiver, pageable);

        List<Notification> notifications = notificationPage.getContent();
        Map<Long, String> articlePublicIds = loadArticlePublicIds(notifications);
        List<NotificationDTO> content = notifications.stream()
                .map(n -> convertToDTO(n, articlePublicIds.get(n.getArticleId())))
                .toList();

        return PageResponseDTO.<NotificationDTO>builder()
                .content(content)
                .page(notificationPage.getNumber())
                .size(notificationPage.getSize())
                .totalElements(notificationPage.getTotalElements())
                .totalPages(notificationPage.getTotalPages())
                .first(notificationPage.isFirst())
                .last(notificationPage.isLast())
                .build();
    }

    /**
     * 获取未读数量 + 总数。
     */
    public NotificationCountDTO getCounts(CurrentUser currentUser) {
        User receiver = activeUser(currentUser);
        long unread = notificationRepository.countByReceiverAndIsReadFalse(receiver);
        long total = notificationRepository.countByReceiver(receiver);
        return NotificationCountDTO.builder()
                .unread(unread)
                .total(total)
                .build();
    }

    /**
     * 标记单条通知为已读（校验归属）。
     */
    @Transactional(timeout = 10)
    public boolean markAsRead(CurrentUser currentUser, Long notificationId) {
        User receiver = activeUser(currentUser);
        int updated = notificationRepository.markAsRead(notificationId, receiver);
        return updated > 0;
    }

    /**
     * 批量标记已读（校验归属）。
     */
    @Transactional(timeout = 15)
    public int batchMarkAsRead(CurrentUser currentUser, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        User receiver = activeUser(currentUser);
        return notificationRepository.batchMarkAsRead(ids, receiver);
    }

    /**
     * 全部标记为已读。
     */
    @Transactional(timeout = 15)
    public int markAllAsRead(CurrentUser currentUser) {
        User receiver = activeUser(currentUser);
        return notificationRepository.markAllAsRead(receiver);
    }

    /**
     * 删除单条通知（校验归属）。
     */
    @Transactional(timeout = 10)
    public boolean deleteNotification(CurrentUser currentUser, Long notificationId) {
        User receiver = activeUser(currentUser);
        int deleted = notificationRepository.deleteByIdAndReceiver(notificationId, receiver);
        return deleted > 0;
    }

    // ==================== 私有转换 ====================

    /** 校验账号可用并加载接收者实体。*/
    private User activeUser(CurrentUser currentUser) {
        authorizationGuard.requireActive(currentUser);
        return userRepository.findById(currentUser.id())
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
    }

    /**
     * 批量加载通知关联文章的对外公开标识，避免逐条查询。
     */
    private Map<Long, String> loadArticlePublicIds(List<Notification> notifications) {
        List<Long> articleIds = notifications.stream()
                .map(Notification::getArticleId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (articleIds.isEmpty()) {
            return Map.of();
        }
        return articleRepository.findPublicIdsByIds(articleIds).stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (String) row[1]));
    }

    private NotificationDTO convertToDTO(Notification n, String articlePublicId) {
        UserProfileDTO senderDTO = UserProfileMapper.toProfile(n.getSender());

        return NotificationDTO.builder()
                .id(n.getId())
                .type(n.getType().name())
                .title(n.getTitle())
                .content(n.getContent())
                .sender(senderDTO)
                .articleId(n.getArticleId())
                .articlePublicId(articlePublicId)
                .commentId(n.getCommentId())
                .isRead(n.getIsRead())
                .createdAt(n.getCreatedAt())
                .build();
    }
}
