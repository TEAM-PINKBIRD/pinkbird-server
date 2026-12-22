package com.pinkbird.server.global.apiPayload.handler;

import com.pinkbird.server.global.apiPayload.ApiResponse;
import com.pinkbird.server.global.apiPayload.code.GeneralErrorCode;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** MVC 예외 처리 밖에서 발생한 서블릿 오류도 공통 형식으로 응답한다. */
@Hidden
@RestController
public class ApiErrorController implements ErrorController {

    /** 오류 디스패치의 HTTP 상태에 대응하는 공통 코드를 반환한다. */
    @RequestMapping("/error")
    public ResponseEntity<ApiResponse<?>> handleError(HttpServletRequest request) {
        Object rawStatus = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        GeneralErrorCode code = Arrays.stream(GeneralErrorCode.values())
                .filter(value -> rawStatus instanceof Integer status
                        && value.getHttpStatus().value() == status)
                .findFirst()
                .orElse(GeneralErrorCode.INTERNAL_SERVER_ERROR);

        return ResponseEntity.status(code.getHttpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.onFailure(code, List.of(code.getMessage())));
    }
}
