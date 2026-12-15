package csulzc.My_Personal_Blogger.api.dto.article;

import csulzc.My_Personal_Blogger.api.dto.common.BaseDTO;
import csulzc.My_Personal_Blogger.api.dto.category.CategoryDTO;
import csulzc.My_Personal_Blogger.api.dto.comment.CommentDTO;
import csulzc.My_Personal_Blogger.api.dto.user.UserProfileDTO;
import lombok.Data;
import lombok.experimental.SuperBuilder;
import lombok.NoArgsConstructor;
import lombok.EqualsAndHashCode;
import csulzc.My_Personal_Blogger.domain.entity.Article;

import java.util.List;

/**
 * 文章详情DTO（用于详情页）
 */
@Data
@SuperBuilder
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ArticleDetailDTO extends BaseDTO {
    private Long id;
    /** 对外公开标识（地址栏/分享使用） */
    private String publicId;
    private String title;
    private String content;
    private String summary;
    private String coverImage;
    private UserProfileDTO author;
    private List<CategoryDTO> categories;
    private List<String> tags;
    private Article.ArticleStatus status;
    private Integer likeCount;
    private Integer favoriteCount;
    private Integer commentCount;
    private Boolean isLiked;        // 当前用户是否点赞
    private Boolean isFavorite;    // 当前用户是否收藏
}