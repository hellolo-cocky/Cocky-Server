package com.cocky.cockyserver.domain.post.dto;

import com.cocky.cockyserver.domain.post.entity.PostCategory;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

/** 게시글 부분 수정. 보내지 않은(null) 필드는 그대로 둔다. 보낸 title/content가 공백뿐이면 400이다. */
public record PostUpdateRequest(
        @Size(max = 200, message = "title은 200자 이하여야 합니다.") String title,
        @Size(max = 10000, message = "content는 10000자 이하여야 합니다.") String content,
        PostCategory category
) {

    @JsonIgnore
    @AssertTrue(message = "title은 비어 있을 수 없습니다.")
    public boolean isTitleValid() {
        return title == null || !title.isBlank();
    }

    @JsonIgnore
    @AssertTrue(message = "content는 비어 있을 수 없습니다.")
    public boolean isContentValid() {
        return content == null || !content.isBlank();
    }
}
