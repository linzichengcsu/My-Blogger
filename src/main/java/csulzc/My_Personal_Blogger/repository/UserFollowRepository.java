package csulzc.My_Personal_Blogger.repository;

import csulzc.My_Personal_Blogger.domain.entity.UserFollow;
import csulzc.My_Personal_Blogger.domain.entity.UserFollowId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserFollowRepository extends BaseRepository<UserFollow, UserFollowId> {

    boolean existsByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    long countByFolloweeId(Long followeeId);

    long countByFollowerId(Long followerId);

    long deleteByFollowerIdAndFolloweeId(Long followerId, Long followeeId);

    /** 某用户的粉丝关系（按关注时间倒序） */
    Page<UserFollow> findByFolloweeId(Long followeeId, Pageable pageable);

    /** 某用户关注的人（按关注时间倒序） */
    Page<UserFollow> findByFollowerId(Long followerId, Pageable pageable);

    /** 当前用户是否关注了给定用户中的某些人（批量，用于列表打标） */
    @Query("SELECT f.followeeId FROM UserFollow f " +
            "WHERE f.followerId = :followerId AND f.followeeId IN :userIds")
    List<Long> findFolloweeIdsByFollowerIdAndFolloweeIdIn(@Param("followerId") Long followerId,
                                                          @Param("userIds") List<Long> userIds);

    /** 给定用户中哪些人关注了当前用户（批量，用于互相关系判断） */
    @Query("SELECT f.followerId FROM UserFollow f " +
            "WHERE f.followeeId = :followeeId AND f.followerId IN :userIds")
    List<Long> findFollowerIdsByFolloweeIdAndFollowerIdIn(@Param("followeeId") Long followeeId,
                                                          @Param("userIds") List<Long> userIds);

    /** 批量统计粉丝数：被关注方 ID -> 粉丝数 */
    @Query("SELECT f.followeeId, COUNT(f) FROM UserFollow f " +
            "WHERE f.followeeId IN :userIds GROUP BY f.followeeId")
    List<Object[]> countFollowersByFolloweeIds(@Param("userIds") List<Long> userIds);

    /** 批量统计关注数：关注方 ID -> 关注数 */
    @Query("SELECT f.followerId, COUNT(f) FROM UserFollow f " +
            "WHERE f.followerId IN :userIds GROUP BY f.followerId")
    List<Object[]> countFollowingByFollowerIds(@Param("userIds") List<Long> userIds);
}
