package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.social.FollowStatusDTO;
import csulzc.My_Personal_Blogger.api.dto.social.FollowUserDTO;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.domain.entity.UserFollow;
import csulzc.My_Personal_Blogger.notification.NotificationTriggeredEvent;
import csulzc.My_Personal_Blogger.repository.UserFollowRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户关注关系服务：关注 / 取关、关系状态、关注与粉丝列表。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FollowService {

    private final UserRepository userRepository;
    private final UserFollowRepository followRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 关注目标用户（幂等：已关注时直接返回最新状态）。
     */
    @Transactional
    public FollowStatusDTO follow(Long followerId, Long followeeId) {
        if (followerId.equals(followeeId)) {
            throw new IllegalArgumentException("不能关注自己");
        }
        requireUser(followerId);
        requireUser(followeeId);

        if (!followRepository.existsByFollowerIdAndFolloweeId(followerId, followeeId)) {
            followRepository.save(UserFollow.builder()
                    .followerId(followerId)
                    .followeeId(followeeId)
                    .createdAt(Instant.now())
                    .build());
            // 纳入统一通知：被关注者会在铃铛中收到 FOLLOW 通知
            eventPublisher.publishEvent(NotificationTriggeredEvent.ofFollow(
                    this, followeeId, followerId));
        }
        return buildStatus(followerId, followeeId);
    }

    /**
     * 取消关注（幂等：未关注时直接返回最新状态）。
     */
    @Transactional
    public FollowStatusDTO unfollow(Long followerId, Long followeeId) {
        if (followerId.equals(followeeId)) {
            throw new IllegalArgumentException("不能取消关注自己");
        }
        requireUser(followeeId);

        followRepository.deleteByFollowerIdAndFolloweeId(followerId, followeeId);
        return buildStatus(followerId, followeeId);
    }

    /**
     * 查询当前用户与目标用户的关系状态与计数；匿名访客 viewerId 为 null。
     */
    public FollowStatusDTO getStatus(Long viewerId, Long targetUserId) {
        requireUser(targetUserId);
        return buildStatus(viewerId, targetUserId);
    }

    /**
     * 目标用户的粉丝列表。
     */
    public PageResponseDTO<FollowUserDTO> getFollowers(Long targetUserId, Long viewerId, int page, int size) {
        requireUser(targetUserId);
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<UserFollow> relationPage = followRepository.findByFolloweeId(targetUserId, pageable);

        List<Long> userIds = relationPage.getContent().stream()
                .map(UserFollow::getFollowerId)
                .toList();
        Map<Long, User> userMap = loadUsers(userIds);
        Set<Long> followedByMe = loadFollowedByMe(viewerId, userIds);

        List<FollowUserDTO> content = relationPage.getContent().stream()
                .filter(relation -> userMap.containsKey(relation.getFollowerId()))
                .map(relation -> toFollowUser(userMap.get(relation.getFollowerId()),
                        relation.getCreatedAt(), followedByMe.contains(relation.getFollowerId())))
                .toList();

        return toPageResponse(relationPage, content);
    }

    /**
     * 目标用户关注的人。
     */
    public PageResponseDTO<FollowUserDTO> getFollowing(Long targetUserId, Long viewerId, int page, int size) {
        requireUser(targetUserId);
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<UserFollow> relationPage = followRepository.findByFollowerId(targetUserId, pageable);

        List<Long> userIds = relationPage.getContent().stream()
                .map(UserFollow::getFolloweeId)
                .toList();
        Map<Long, User> userMap = loadUsers(userIds);
        Set<Long> followedByMe = loadFollowedByMe(viewerId, userIds);

        List<FollowUserDTO> content = relationPage.getContent().stream()
                .filter(relation -> userMap.containsKey(relation.getFolloweeId()))
                .map(relation -> toFollowUser(userMap.get(relation.getFolloweeId()),
                        relation.getCreatedAt(), followedByMe.contains(relation.getFolloweeId())))
                .toList();

        return toPageResponse(relationPage, content);
    }

    /**
     * 统计粉丝数。
     */
    public long countFollowers(Long userId) {
        return followRepository.countByFolloweeId(userId);
    }

    /**
     * 统计关注数。
     */
    public long countFollowing(Long userId) {
        return followRepository.countByFollowerId(userId);
    }

    private FollowStatusDTO buildStatus(Long viewerId, Long targetUserId) {
        boolean following = viewerId != null
                && followRepository.existsByFollowerIdAndFolloweeId(viewerId, targetUserId);
        boolean followedBy = viewerId != null
                && followRepository.existsByFollowerIdAndFolloweeId(targetUserId, viewerId);
        return FollowStatusDTO.builder()
                .userId(targetUserId)
                .following(following)
                .followedBy(followedBy)
                .followerCount(followRepository.countByFolloweeId(targetUserId))
                .followingCount(followRepository.countByFollowerId(targetUserId))
                .build();
    }

    private Map<Long, User> loadUsers(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private Set<Long> loadFollowedByMe(Long viewerId, List<Long> userIds) {
        if (viewerId == null || userIds.isEmpty()) {
            return Set.of();
        }
        return new HashSet<>(followRepository.findFolloweeIdsByFollowerIdAndFolloweeIdIn(viewerId, userIds));
    }

    private FollowUserDTO toFollowUser(User user, Instant followedAt, boolean followedByMe) {
        return FollowUserDTO.builder()
                .id(user.getId())
                .publicId(user.getPublicId())
                .username(user.getUsername())
                .displayName(user.getDisplayName())
                .avatar(user.getAvatar())
                .bio(user.getBio())
                .followedAt(followedAt)
                .followedByMe(followedByMe)
                .build();
    }

    private PageResponseDTO<FollowUserDTO> toPageResponse(Page<?> page, List<FollowUserDTO> content) {
        return PageResponseDTO.<FollowUserDTO>builder()
                .content(content)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .build();
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
    }
}
