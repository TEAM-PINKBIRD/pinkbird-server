package com.pinkbird.server.health.presentation;

import com.pinkbird.server.global.apiPayload.ApiResponse;
import com.pinkbird.server.global.apiPayload.code.GeneralSuccessCode;
import com.pinkbird.server.health.presentation.dto.HealthResponse;
import com.pinkbird.server.health.presentation.swagger.HealthApi;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 초기 서버 동작과 공통 응답 형식 확인을 위한 헬스 체크다. */
@RestController
public class HealthController implements HealthApi {

    /** 애플리케이션의 HTTP 응답 가능 여부를 반환한다. */
    @Override
    @GetMapping("/api/health")
    public ResponseEntity<ApiResponse<HealthResponse>> health() {
        GeneralSuccessCode code = GeneralSuccessCode.OK;
        return ResponseEntity.status(code.getHttpStatus()).body(ApiResponse.onSuccess(code, new HealthResponse("UP")));
    }
}
