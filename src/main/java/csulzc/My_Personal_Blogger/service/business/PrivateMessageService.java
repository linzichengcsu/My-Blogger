package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.api.dto.social.ConversationDTO;
import csulzc.My_Personal_Blogger.api.dto.social.ConversationSummaryDTO;
import csulzc.My_Personal_Blogger.api.dto.social.PrivateMessageDTO;
import csulzc.My_Personal_Blogger.api.dto.social.SyncedConversationDTO;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.domain.entity.UserPrivateMessage;
import csulzc.My_Personal_Blogger.domain.entity.UserPrivateMessageId;
import csulzc.My_Personal_Blogger.notification.NotificationTriggeredEvent;
import csulzc.My_Personal_Blogger.repository.UserFollowRepository;
import csulzc.My_Personal_Blogger.repository.UserPrivateMessageRepository;
import csulzc.My_Personal_Blogger.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户私信服务。
 *
 * <p>私信在用户主动点击「同步私信记录」前仅保存在服务端内存中，不写入数据库；
 * 同步时把当前会话快照序列化后落库，且每个用户只保存一份属于自己的快照。</p>
 *
 * <p>发送限制：双方存在任一方向的关注关系时可自由发送；否则当前用户只能在
 * 对方最后一条消息之后发送 1 条，必须等待对方回复后才能继续。</p>
 */
@Service
@RequiredArgsConstructor
public class PrivateMessageService {

    private static final int MAX_MESSAGE_LENGTH = 1000;
    private static final int MAX_MESSAGES_PER_CONVERSATION = 200;

    private final UserRepository userRepository;
    private final UserFollowRepository followRepository;
    private final UserPrivateMessageRepository messageRepository;
    private final ObjectMapper objectMapper;
    private final ApplicationEventPublisher eventPublisher;

    /** 会话键（小 ID:大 ID）-> 内存中的消息列表；未同步前不落库 */
    private final Map<String, List<StoredMessage>> conversations = new ConcurrentHashMap<>();

    /**
     * 获取与某位用户的实时会话。
     */
    public ConversationDTO getConversation(Long viewerId, Long peerId) {
        User viewer = requireUser(viewerId);
        User peer = requirePeer(viewerId, peerId);
        List<StoredMessage> snapshot = snapshot(viewerId, peerId);
        ConnectionState state = connectionState(viewerId, peerId, snapshot);
        return buildConversation(viewer, peer, snapshot, state);
    }

    /**
     * 发送一条私信（仅存内存）。
     */
    public PrivateMessageDTO send(Long senderId, Long peerId, String rawContent) {
        String content = rawContent == null ? "" : rawContent.trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }
        if (content.length() > MAX_MESSAGE_LENGTH) {
            throw new IllegalArgumentException("单条消息不能超过 " + MAX_MESSAGE_LENGTH + " 个字符");
        }

        User sender = requireUser(senderId);
        User peer = requirePeer(senderId, peerId);
        String key = conversationKey(senderId, peerId);
        List<StoredMessage> messages = conversations.computeIfAbsent(key, k -> new ArrayList<>());

        StoredMessage message;
        synchronized (messages) {
            ConnectionState state = connectionState(senderId, peerId, messages);
            if (!state.canSend()) {
                throw new IllegalArgumentException(state.limitReason());
            }
            message = new StoredMessage(UUID.randomUUID().toString(), senderId, content, Instant.now());
            if (messages.size() >= MAX_MESSAGES_PER_CONVERSATION) {
                messages.remove(0);
            }
            messages.add(message);
        }

        // 纳入统一通知：收信者铃铛中会出现 PRIVATE_MESSAGE；通知正文不包含私信内容
        eventPublisher.publishEvent(NotificationTriggeredEvent.ofPrivateMessage(
                this, peerId, senderId));
        return toDto(message, senderId, sender.getUsername());
    }

    /**
     * 当前用户参与的全部实时会话摘要。
     */
    public List<ConversationSummaryDTO> listConversations(Long viewerId) {
        List<ConversationSnapshot> snapshots = new ArrayList<>();
        for (Map.Entry<String, List<StoredMessage>> entry : conversations.entrySet()) {
            Long peerId = peerOf(entry.getKey(), viewerId);
            if (peerId == null) {
                continue;
            }
            List<StoredMessage> messages = entry.getValue();
            StoredMessage last;
            boolean peerReplied = false;
            synchronized (messages) {
                if (messages.isEmpty()) {
                    continue;
                }
                last = messages.get(messages.size() - 1);
                peerReplied = messages.stream().anyMatch(message -> !message.senderId().equals(viewerId));
            }
            snapshots.add(new ConversationSnapshot(peerId, last, peerReplied));
        }
        if (snapshots.isEmpty()) {
            return List.of();
        }

        List<Long> peerIds = snapshots.stream().map(ConversationSnapshot::peerId).distinct().toList();
        Map<Long, User> userMap = loadUsers(peerIds);
        Set<Long> iFollow = new HashSet<>(
                followRepository.findFolloweeIdsByFollowerIdAndFolloweeIdIn(viewerId, peerIds));
        Set<Long> followMe = new HashSet<>(
                followRepository.findFollowerIdsByFolloweeIdAndFollowerIdIn(viewerId, peerIds));

        List<ConversationSummaryDTO> result = new ArrayList<>();
        for (ConversationSnapshot snapshot : snapshots) {
            User peer = userMap.get(snapshot.peerId());
            if (peer == null) {
                continue;
            }
            boolean connected = iFollow.contains(snapshot.peerId()) || followMe.contains(snapshot.peerId());
            boolean canSend = connected || snapshot.peerReplied()
                    || !snapshot.last().senderId().equals(viewerId);
            result.add(ConversationSummaryDTO.builder()
                    .peerId(peer.getId())
                    .peerPublicId(peer.getPublicId())
                    .peerUsername(peer.getUsername())
                    .peerDisplayName(peer.getDisplayName())
                    .peerAvatar(peer.getAvatar())
                    .lastMessage(snapshot.last().content())
                    .lastMessageAt(snapshot.last().sentAt())
                    .connected(connected)
                    .canSend(canSend)
                    .build());
        }
        result.sort(Comparator.comparing(ConversationSummaryDTO::getLastMessageAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    /**
     * 用户主动点击「同步私信记录」：把当前会话快照写入数据库（仅本人可见）。
     */
    @Transactional
    public SyncedConversationDTO syncConversation(Long ownerId, Long peerId) {
        User owner = requireUser(ownerId);
        User peer = requirePeer(ownerId, peerId);
        List<StoredMessage> snapshot = snapshot(ownerId, peerId);
        if (snapshot.isEmpty()) {
            throw new IllegalArgumentException("暂无可同步的私信记录");
        }

        List<PrivateMessageDTO> messages = toDtos(snapshot, ownerId, owner.getUsername(), peer.getUsername());
        String json;
        try {
            json = objectMapper.writeValueAsString(messages);
        } catch (Exception e) {
            throw new IllegalStateException("私信记录序列化失败", e);
        }

        UserPrivateMessageId id = new UserPrivateMessageId(ownerId, peerId);
        UserPrivateMessage record = messageRepository.findById(id)
                .orElseGet(() -> UserPrivateMessage.builder()
                        .senderId(ownerId)
                        .receiverId(peerId)
                        .build());
        record.setContent(json);
        record.setMessageCount(messages.size());
        record.setLastMessageAt(messages.get(messages.size() - 1).getSentAt());
        record.setSyncedAt(Instant.now());

        UserPrivateMessage saved = messageRepository.save(record);
        return buildSyncedDto(saved, peer, messages);
    }

    /**
     * 当前用户已同步的私信记录列表（不含正文）。
     */
    public List<SyncedConversationDTO> listSyncedConversations(Long ownerId) {
        List<Object[]> rows = messageRepository.findMetadataBySenderId(ownerId);
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> peerIds = rows.stream()
                .map(row -> ((Number) row[1]).longValue())
                .distinct()
                .toList();
        Map<Long, User> userMap = loadUsers(peerIds);

        List<SyncedConversationDTO> result = new ArrayList<>();
        for (Object[] row : rows) {
            Long receiverId = ((Number) row[1]).longValue();
            User peer = userMap.get(receiverId);
            if (peer == null) {
                continue;
            }
            result.add(SyncedConversationDTO.builder()
                    .peerId(receiverId)
                    .peerPublicId(peer.getPublicId())
                    .peerUsername(peer.getUsername())
                    .peerDisplayName(peer.getDisplayName())
                    .peerAvatar(peer.getAvatar())
                    .messageCount(((Number) row[2]).intValue())
                    .lastMessageAt((Instant) row[3])
                    .syncedAt((Instant) row[4])
                    .build());
        }
        return result;
    }

    /**
     * 读取某条已同步私信记录的正文（仅数据归属者可读）。
     */
    public SyncedConversationDTO getSyncedConversation(Long ownerId, Long peerId) {
        User peer = requirePeer(ownerId, peerId);
        UserPrivateMessage record = messageRepository.findById(new UserPrivateMessageId(ownerId, peerId))
                .orElseThrow(() -> new EntityNotFoundException("尚未同步该会话的私信记录"));

        List<PrivateMessageDTO> messages;
        try {
            messages = objectMapper.readValue(record.getContent(), new TypeReference<List<PrivateMessageDTO>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("私信记录解析失败", e);
        }
        for (PrivateMessageDTO message : messages) {
            message.setMine(ownerId.equals(message.getSenderId()));
        }
        return buildSyncedDto(record, peer, messages);
    }

    private ConnectionState connectionState(Long viewerId, Long peerId, List<StoredMessage> messages) {
        boolean following = followRepository.existsByFollowerIdAndFolloweeId(viewerId, peerId);
        boolean followedBy = followRepository.existsByFollowerIdAndFolloweeId(peerId, viewerId);
        if (following || followedBy) {
            return new ConnectionState(true, true, null);
        }
        // 未建立关注关系：对方回复前只能发送 1 条；一旦对方回复过，即视为同意继续沟通
        boolean viewerSent = false;
        boolean peerReplied = false;
        for (StoredMessage message : messages) {
            if (message.senderId().equals(viewerId)) {
                viewerSent = true;
            } else {
                peerReplied = true;
            }
        }
        if (viewerSent && !peerReplied) {
            return new ConnectionState(false, false, "对方回复后才能继续发送消息");
        }
        return new ConnectionState(false, true, null);
    }

    private ConversationDTO buildConversation(User viewer, User peer,
                                              List<StoredMessage> messages, ConnectionState state) {
        List<PrivateMessageDTO> dtos = toDtos(messages, viewer.getId(), viewer.getUsername(), peer.getUsername());
        return ConversationDTO.builder()
                .peerId(peer.getId())
                .peerPublicId(peer.getPublicId())
                .peerUsername(peer.getUsername())
                .peerDisplayName(peer.getDisplayName())
                .peerAvatar(peer.getAvatar())
                .messages(dtos)
                .connected(state.connected())
                .canSend(state.canSend())
                .limitReason(state.limitReason())
                .lastMessageAt(dtos.isEmpty() ? null : dtos.get(dtos.size() - 1).getSentAt())
                .build();
    }

    private List<PrivateMessageDTO> toDtos(List<StoredMessage> messages, Long viewerId,
                                           String viewerName, String peerName) {
        return messages.stream()
                .map(message -> toDto(message, viewerId,
                        message.senderId().equals(viewerId) ? viewerName : peerName))
                .toList();
    }

    private PrivateMessageDTO toDto(StoredMessage message, Long viewerId, String senderName) {
        return PrivateMessageDTO.builder()
                .id(message.id())
                .senderId(message.senderId())
                .senderName(senderName)
                .content(message.content())
                .sentAt(message.sentAt())
                .mine(message.senderId().equals(viewerId))
                .build();
    }

    private SyncedConversationDTO buildSyncedDto(UserPrivateMessage record, User peer,
                                                 List<PrivateMessageDTO> messages) {
        return SyncedConversationDTO.builder()
                .peerId(peer.getId())
                .peerPublicId(peer.getPublicId())
                .peerUsername(peer.getUsername())
                .peerDisplayName(peer.getDisplayName())
                .peerAvatar(peer.getAvatar())
                .messageCount(record.getMessageCount())
                .lastMessageAt(record.getLastMessageAt())
                .syncedAt(record.getSyncedAt())
                .messages(messages)
                .build();
    }

    /**
     * 取会话快照。外层同步于消息列表，避免读取时被并发追加修改。
     */
    private List<StoredMessage> snapshot(Long viewerId, Long peerId) {
        List<StoredMessage> messages = conversations.get(conversationKey(viewerId, peerId));
        if (messages == null) {
            return List.of();
        }
        synchronized (messages) {
            return List.copyOf(messages);
        }
    }

    private String conversationKey(Long a, Long b) {
        long low = Math.min(a, b);
        long high = Math.max(a, b);
        return low + ":" + high;
    }

    private Long peerOf(String key, Long viewerId) {
        String[] parts = key.split(":");
        if (parts.length != 2) {
            return null;
        }
        Long first = Long.valueOf(parts[0]);
        Long second = Long.valueOf(parts[1]);
        if (first.equals(viewerId)) {
            return second;
        }
        if (second.equals(viewerId)) {
            return first;
        }
        return null;
    }

    private Map<Long, User> loadUsers(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
    }

    private User requireUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("用户不存在"));
    }

    private User requirePeer(Long viewerId, Long peerId) {
        if (viewerId.equals(peerId)) {
            throw new IllegalArgumentException("不能给自己发送私信");
        }
        return requireUser(peerId);
    }

    private record StoredMessage(String id, Long senderId, String content, Instant sentAt) {
    }

    private record ConnectionState(boolean connected, boolean canSend, String limitReason) {
    }

    private record ConversationSnapshot(Long peerId, StoredMessage last, boolean peerReplied) {
    }
}
