package com.cocky.cockyserver.global.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * 모든 목록 API가 쓰는 공통 페이지 응답. Spring의 {@link Page}를 그대로 직렬화하면 내부 필드(pageable, sort 등)가
 * Spring 버전에 따라 바뀔 수 있어서 필요한 값만 직접 정의한다.
 *
 * <p>content/page/size/totalElements/totalPages가 공통 형식이고, number/first/last/numberOfElements/empty는
 * 예전에 Spring Page를 그대로 내려주던 목록(내 제출, 오답 노트)을 쓰던 화면이 깨지지 않도록 같은 이름으로 남긴 호환 필드다
 * (number는 page와 같은 값). 단 Spring 내부 필드인 pageable/sort는 더 이상 내려가지 않는다.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        int number,
        boolean first,
        boolean last,
        int numberOfElements,
        boolean empty) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages(), page.getNumber(), page.isFirst(), page.isLast(),
                page.getNumberOfElements(), page.isEmpty());
    }
}
