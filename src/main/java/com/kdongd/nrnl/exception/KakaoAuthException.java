package com.kdongd.nrnl.exception;

import org.springframework.http.HttpStatus;

// 카카오 로그인·계정 연결 실패. GlobalExceptionHandler가 다른 API와 같은 ErrorResponse 형식으로 변환한다.
public class KakaoAuthException extends RuntimeException {

    private final HttpStatus status;

    private KakaoAuthException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public static KakaoAuthException badRequest(String message) {
        return new KakaoAuthException(HttpStatus.BAD_REQUEST, message);
    }

    public static KakaoAuthException unauthorized(String message) {
        return new KakaoAuthException(HttpStatus.UNAUTHORIZED, message);
    }

    public static KakaoAuthException conflict(String message) {
        return new KakaoAuthException(HttpStatus.CONFLICT, message);
    }

    public static KakaoAuthException badGateway(String message) {
        return new KakaoAuthException(HttpStatus.BAD_GATEWAY, message);
    }

    public static KakaoAuthException serviceUnavailable(String message) {
        return new KakaoAuthException(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
