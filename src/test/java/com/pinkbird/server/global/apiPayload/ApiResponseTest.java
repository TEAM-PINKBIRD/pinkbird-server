package com.pinkbird.server.global.apiPayload;

import static org.assertj.core.api.Assertions.assertThat;

import com.pinkbird.server.global.apiPayload.code.GeneralErrorCode;
import com.pinkbird.server.global.apiPayload.code.GeneralSuccessCode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 공통 응답 팩토리의 성공 및 실패 계약을 검증한다. */
class ApiResponseTest {

    /** 결과가 있는 성공 응답을 검증한다. */
    @Test
    void successContainsResult() {
        ApiResponse<String> response = ApiResponse.onSuccess(GeneralSuccessCode.OK, "UP");
        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getCode()).isEqualTo("COMMON_200_001");
        assertThat(response.getResult()).isEqualTo("UP");
        assertThat(response.getErrorDetail()).isNull();
    }

    /** 실패 응답은 오류 코드와 검증 상세 정보를 포함한다. */
    @Test
    void failureContainsDetails() {
        ApiResponse<Void> response = ApiResponse.onFailure(GeneralErrorCode.VALIDATION_ERROR, List.of("name: 필수 입력"));
        assertThat(response.isSuccess()).isFalse();
        assertThat(response.getCode()).isEqualTo("COMMON_400_002");
        assertThat(response.getResult()).isNull();
        assertThat(response.getErrorDetail()).containsExactly("name: 필수 입력");
    }
}
