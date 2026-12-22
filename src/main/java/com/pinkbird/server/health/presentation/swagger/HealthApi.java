package com.pinkbird.server.health.presentation.swagger;

import com.pinkbird.server.global.apiPayload.ApiResponse;
import com.pinkbird.server.health.presentation.dto.HealthResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;

/** 서버 상태 조회 API의 Swagger 문서 정의다. */
@Tag(name = "Health")
public interface HealthApi {

    /** 서버 상태 조회의 API 명세를 정의한다. */
    @Operation(summary = "서버 상태 확인", description = "서버가 HTTP 요청을 처리할 수 있는지 확인합니다.")
    ResponseEntity<ApiResponse<HealthResponse>> health();
}
