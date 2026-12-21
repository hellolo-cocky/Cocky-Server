package com.cocky.cockyserver.domain.post.dto;

import com.cocky.cockyserver.domain.post.entity.PostCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PostCreateRequest(
        @NotBlank(message = "title은 필수입니다.")
        @Size(max = 200, message = "title은 200자 이하여야 합니다.") String title,
        @NotBlank(message = "content는 필수입니다.")
        @Size(max = 10000, message = "content는 10000자 이하여야 합니다.") String content,
        @NotNull(message = "category는 필수입니다.") PostCategory category
) {
}
