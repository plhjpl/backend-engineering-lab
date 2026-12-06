package com.lab.backend.common.web;

import java.util.List;

import org.springframework.data.domain.Page;

/**
 * 페이지 응답 형식. Spring의 Page(PageImpl)를 그대로 JSON으로 내보내면 내부 구조가 노출되고
 * 버전에 따라 형식이 바뀔 수 있어(Spring Data도 경고한다) API 계약을 직접 정한다.
 */
public record PageResponse<T>(List<T> content, int page, int size,
                              long totalElements, int totalPages, boolean hasNext) {

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.hasNext());
    }
}
