package csulzc.My_Personal_Blogger.service.business;

import csulzc.My_Personal_Blogger.domain.entity.Article;
import csulzc.My_Personal_Blogger.domain.entity.User;
import csulzc.My_Personal_Blogger.repository.ArticleLikeRepository;
import csulzc.My_Personal_Blogger.repository.ArticleRepository;
import csulzc.My_Personal_Blogger.repository.ArticleTagRepository;
import csulzc.My_Personal_Blogger.search.ArticleIndexEvent;
import csulzc.My_Personal_Blogger.search.ArticleIndexPayload;
import csulzc.My_Personal_Blogger.security.AuthorizationGuard;
import csulzc.My_Personal_Blogger.security.CurrentUser;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 文章删除用例。
 *
 * <p>从 {@link ArticleService} 拆出：删除会同时清理分类关联、标签关联、点赞记录与评论，
 * 涉及的仓储依赖与文章读写主流程不同，独立成服务可让 {@code ArticleService} 保持聚焦。</p>
 *
 * <p>评论清理复用 {@link CommentService}（评论数据由其负责），
 * 本服务仅直接依赖文章、点赞、标签三个仓储。</p>
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ArticleDeletionService {

    /** 批量 IN 子句的单批上限，避免超长 IN 子句导致性能退化或超限 */
    private static final int BATCH_SIZE = 500;

    private final ArticleRepository articleRepository;
    private final ArticleLikeRepository articleLikeRepository;
    private final ArticleTagRepository articleTagRepository;
    private final CommentService commentService;
    private final AuthorizationGuard authorizationGuard;
    private final ApplicationEventPublisher applicationEventPublisher;

    /**
     * 删除单篇文章（作者或管理员）。
     */
    @Transactional(timeout = 30)
    public void deleteArticle(Long articleId, CurrentUser currentUser) {
        Article article = articleRepository.findById(articleId)
                .orElseThrow(() -> new EntityNotFoundException("文章不存在"));

        User author = article.getAuthor();
        if (author == null) {
            throw new IllegalStateException("文章作者信息缺失");
        }
        authorizationGuard.requireOwnerOrAdmin(currentUser, author.getId(), "文章");

        // 先删分类关联与评论（各一条批量 SQL），再删文章本身；
        // 评论先删回复再删顶级，避免自引用外键约束冲突
        articleRepository.deleteCategoryMappings(articleId);
        articleTagRepository.deleteByArticleId(articleId);
        articleLikeRepository.deleteByArticleId(articleId);
        commentService.deleteCommentsByArticle(article);
        articleRepository.deleteByIdDirect(articleId);

        // 事务提交后从 Elasticsearch 删除对应文档
        publishDeleteEvent(articleId);
    }

    /**
     * 批量删除文章（管理员）。
     */
    @Transactional(timeout = 120)
    public int batchDeleteArticles(List<Long> articleIds) {
        if (articleIds == null || articleIds.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (List<Long> batch : partition(articleIds, BATCH_SIZE)) {
            // 先清理评论（先回复后顶级）与分类关联，避免外键约束失败
            commentService.deleteCommentsByArticleIds(batch);
            articleRepository.batchDeleteCategoryMappings(batch);
            articleTagRepository.deleteByArticleIdIn(batch);
            articleLikeRepository.deleteByArticleIdIn(batch);
            total += articleRepository.batchDeleteByIds(batch);
            // 事务提交后从 Elasticsearch 批量删除
            publishBulkDeleteEvent(batch);
        }
        return total;
    }

    /**
     * 将大列表切分为指定大小的批次（避免超长 IN 子句）
     */
    private List<List<Long>> partition(List<Long> ids, int size) {
        List<List<Long>> parts = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += size) {
            parts.add(new ArrayList<>(ids.subList(i, Math.min(i + size, ids.size()))));
        }
        return parts;
    }

    /**
     * 发布单篇文章删除事件（事务提交后删除 ES 文档）
     */
    private void publishDeleteEvent(Long articleId) {
        applicationEventPublisher.publishEvent(new ArticleIndexEvent(
                this, ArticleIndexEvent.Operation.DELETE,
                List.of(ArticleIndexPayload.builder().articleId(articleId).build())));
    }

    /**
     * 发布批量删除事件（事务提交后批量删除 ES 文档）
     */
    private void publishBulkDeleteEvent(List<Long> articleIds) {
        if (articleIds == null || articleIds.isEmpty()) {
            return;
        }
        List<ArticleIndexPayload> payloads = articleIds.stream()
                .map(id -> ArticleIndexPayload.builder().articleId(id).build())
                .toList();
        applicationEventPublisher.publishEvent(new ArticleIndexEvent(
                this, ArticleIndexEvent.Operation.BULK_DELETE, payloads));
    }
}
