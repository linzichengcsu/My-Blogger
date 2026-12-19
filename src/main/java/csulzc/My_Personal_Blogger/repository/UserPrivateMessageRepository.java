package csulzc.My_Personal_Blogger.repository;

import csulzc.My_Personal_Blogger.domain.entity.UserPrivateMessage;
import csulzc.My_Personal_Blogger.domain.entity.UserPrivateMessageId;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserPrivateMessageRepository extends BaseRepository<UserPrivateMessage, UserPrivateMessageId> {

    /**
     * 仅查询同步记录元数据，避免列表接口把会话正文（LOB）整条加载进内存。
     * 返回列顺序：senderId, receiverId, messageCount, lastMessageAt, syncedAt
     */
    @Query("SELECT m.senderId, m.receiverId, m.messageCount, m.lastMessageAt, m.syncedAt " +
            "FROM UserPrivateMessage m WHERE m.senderId = :senderId ORDER BY m.syncedAt DESC")
    List<Object[]> findMetadataBySenderId(@Param("senderId") Long senderId);
}
