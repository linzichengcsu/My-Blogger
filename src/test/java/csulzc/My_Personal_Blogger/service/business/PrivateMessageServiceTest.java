package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.social.ConversationDTO;
import csulzc.My_Personal_Blogger.api.dto.social.SyncedConversationDTO;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.domain.entity.UserFollow;
import csulzc.My_Personal_Blogger.domain.entity.UserPrivateMessage;
import csulzc.My_Personal_Blogger.domain.entity.UserPrivateMessageId;
import csulzc.My_Personal_Blogger.repository.UserFollowRepository;
import csulzc.My_Personal_Blogger.repository.UserPrivateMessageRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
@Import({PrivateMessageService.class, PrivateMessageServiceTest.JacksonTestConfig.class})
@DisplayName("PrivateMessageService 私信测试")
class PrivateMessageServiceTest {

    @TestConfiguration
    static class JacksonTestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired
    private PrivateMessageService privateMessageService;

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserFollowRepository followRepository;

    @Autowired
    private UserPrivateMessageRepository messageRepository;

    private User alice;
    private User bob;

    @BeforeEach
    void setUp() {
        alice = persistUser("alice");
        bob = persistUser("bob");
    }

    @Test
    @DisplayName("未互相关注：对方回复前只能发送 1 条")
    void send_withoutConnection_limitedToOneMessage() {
        privateMessageService.send(alice.getId(), bob.getId(), "你好");

        assertThatThrownBy(() -> privateMessageService.send(alice.getId(), bob.getId(), "在吗"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("回复");

        ConversationDTO viewer = privateMessageService.getConversation(alice.getId(), bob.getId());
        assertThat(viewer.isConnected()).isFalse();
        assertThat(viewer.isCanSend()).isFalse();
        assertThat(viewer.getMessages()).hasSize(1);
        assertThat(viewer.getMessages().get(0).isMine()).isTrue();
    }

    @Test
    @DisplayName("对方回复后解除单条限制")
    void send_afterReply_allowed() {
        privateMessageService.send(alice.getId(), bob.getId(), "你好");
        privateMessageService.send(bob.getId(), alice.getId(), "你好呀");

        ConversationDTO conversation = privateMessageService.getConversation(alice.getId(), bob.getId());
        assertThat(conversation.isCanSend()).isTrue();
        assertThat(conversation.getMessages()).hasSize(2);

        privateMessageService.send(alice.getId(), bob.getId(), "很高兴认识你");
        assertThat(privateMessageService.getConversation(alice.getId(), bob.getId()).getMessages()).hasSize(3);
    }

    @Test
    @DisplayName("存在关注关系时可连续发送")
    void send_withFollowRelation_notLimited() {
        followRepository.save(UserFollow.builder()
                .followerId(alice.getId())
                .followeeId(bob.getId())
                .createdAt(Instant.now())
                .build());

        privateMessageService.send(alice.getId(), bob.getId(), "第一条");
        privateMessageService.send(alice.getId(), bob.getId(), "第二条");

        ConversationDTO conversation = privateMessageService.getConversation(alice.getId(), bob.getId());
        assertThat(conversation.isConnected()).isTrue();
        assertThat(conversation.isCanSend()).isTrue();
        assertThat(conversation.getMessages()).hasSize(2);

        assertThat(privateMessageService.listConversations(alice.getId())).hasSize(1);
    }

    @Test
    @DisplayName("只有点击同步后才会写入数据库，且每个用户只保存自己的快照")
    void sync_onlyOnDemandAndScopedToOwner() {
        privateMessageService.send(alice.getId(), bob.getId(), "第一条");
        privateMessageService.send(bob.getId(), alice.getId(), "第二条");

        assertThat(messageRepository.count()).isZero();

        SyncedConversationDTO synced = privateMessageService.syncConversation(alice.getId(), bob.getId());
        assertThat(synced.getMessageCount()).isEqualTo(2);
        assertThat(synced.getMessages()).hasSize(2);
        assertThat(messageRepository.count()).isEqualTo(1);

        UserPrivateMessage record = messageRepository
                .findById(new UserPrivateMessageId(alice.getId(), bob.getId()))
                .orElseThrow();
        assertThat(record.getMessageCount()).isEqualTo(2);
        assertThat(record.getContent()).contains("第一条").contains("第二条");
        assertThat(messageRepository.findById(new UserPrivateMessageId(bob.getId(), alice.getId()))).isEmpty();

        List<SyncedConversationDTO> list = privateMessageService.listSyncedConversations(alice.getId());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getMessages()).isNull();

        SyncedConversationDTO detail = privateMessageService.getSyncedConversation(alice.getId(), bob.getId());
        assertThat(detail.getMessages()).hasSize(2);
        assertThat(detail.getMessages().get(0).getContent()).isEqualTo("第一条");
        assertThat(detail.getMessages().get(0).isMine()).isTrue();
    }

    @Test
    @DisplayName("不能给自己发送私信")
    void send_toSelf_rejected() {
        assertThatThrownBy(() -> privateMessageService.send(alice.getId(), alice.getId(), "hello"))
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
