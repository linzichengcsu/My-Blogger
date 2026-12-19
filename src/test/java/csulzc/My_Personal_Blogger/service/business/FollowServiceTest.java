package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.common.PageResponseDTO;
import csulzc.My_Personal_Blogger.api.dto.social.FollowStatusDTO;
import csulzc.My_Personal_Blogger.api.dto.social.FollowUserDTO;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.repository.UserFollowRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@Import(FollowService.class)
@DisplayName("FollowService 关注关系测试")
class FollowServiceTest {

    @Autowired
    private FollowService followService;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserFollowRepository followRepository;

    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        alice = persistUser("alice");
        bob = persistUser("bob");
    }

    @Test
    @DisplayName("关注：建立关系并更新双方计数")
    void follow_createsRelationAndUpdatesCounts() {
        FollowStatusDTO status = followService.follow(alice.getId(), bob.getId());

        assertThat(status.isFollowing()).isTrue();
        assertThat(status.getFollowerCount()).isEqualTo(1);
        assertThat(status.getFollowingCount()).isZero();
        assertThat(followRepository.existsByFollowerIdAndFolloweeId(alice.getId(), bob.getId())).isTrue();

        FollowStatusDTO reverse = followService.getStatus(bob.getId(), alice.getId());
        assertThat(reverse.isFollowing()).isFalse();
        assertThat(reverse.isFollowedBy()).isTrue();
        assertThat(reverse.getFollowerCount()).isZero();
        assertThat(reverse.getFollowingCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("关注/粉丝列表：返回用户与关注时间")
    void lists_returnRelatedUsers() {
        followService.follow(alice.getId(), bob.getId());

        PageResponseDTO<FollowUserDTO> followers =
                followService.getFollowers(bob.getId(), alice.getId(), 0, 10);
        assertThat(followers.getTotalElements()).isEqualTo(1);
        assertThat(followers.getContent()).hasSize(1);
        assertThat(followers.getContent().get(0).getUsername()).isEqualTo("alice");
        assertThat(followers.getContent().get(0).getFollowedAt()).isNotNull();
        assertThat(followers.getContent().get(0).isFollowedByMe()).isFalse();

        PageResponseDTO<FollowUserDTO> following =
                followService.getFollowing(alice.getId(), alice.getId(), 0, 10);
        assertThat(following.getTotalElements()).isEqualTo(1);
        assertThat(following.getContent().get(0).getUsername()).isEqualTo("bob");
        assertThat(following.getContent().get(0).isFollowedByMe()).isTrue();
    }

    @Test
    @DisplayName("取消关注：幂等且计数归零")
    void unfollow_removesRelation() {
        followService.follow(alice.getId(), bob.getId());

        FollowStatusDTO first = followService.unfollow(alice.getId(), bob.getId());
        FollowStatusDTO second = followService.unfollow(alice.getId(), bob.getId());

        assertThat(first.isFollowing()).isFalse();
        assertThat(first.getFollowerCount()).isZero();
        assertThat(second.isFollowing()).isFalse();
        assertThat(followRepository.countByFolloweeId(bob.getId())).isZero();
    }

    @Test
    @DisplayName("不能关注自己")
    void follow_selfRejected() {
        assertThatThrownBy(() -> followService.follow(alice.getId(), alice.getId()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("自己");
    }

    private User persistUser(String username) {
        User user = User.builder()
                .username(username)
                .email(username + "@test.com")
                .passwordHash("hash")
                .displayName(username)
                .status(User.UserStatus.ACTIVE)
                .role(User.UserRole.USER)
                .build();
        entityManager.persist(user);
        entityManager.flush();
        return userRepository.findById(user.getId()).orElseThrow();
    }
}
