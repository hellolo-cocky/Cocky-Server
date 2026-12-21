package com.cocky.cockyserver.domain.post.dto;

import java.util.List;
import org.springframework.data.domain.Page;

public record PostPageResponse(List<PostListItemResponse> content, int page, int totalPages) {

    public static PostPageResponse from(Page<PostListItemResponse> page) {
        return new PostPageResponse(page.getContent(), page.getNumber(), page.getTotalPages());
    }
}
