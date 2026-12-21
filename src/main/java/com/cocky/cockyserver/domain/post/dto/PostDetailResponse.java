package com.cocky.cockyserver.domain.post.dto;

import com.cocky.cockyserver.domain.post.entity.Post;
import com.cocky.cockyserver.domain.post.entity.PostCategory;
import java.time.LocalDateTime;

public record PostDetailResponse(Long postId, PostCategory category, String title, String content,
                                 String authorName, boolean isMine, LocalDateTime createdAt) {

    public static PostDetailResponse of(Post post, Long viewerId) {
        return new PostDetailResponse(post.getId(), post.getCategory(), post.getTitle(), post.getContent(),
                PostAuthor.displayName(post.getUser()), post.getUser().getId().equals(viewerId),
                post.getCreatedAt());
    }
}
