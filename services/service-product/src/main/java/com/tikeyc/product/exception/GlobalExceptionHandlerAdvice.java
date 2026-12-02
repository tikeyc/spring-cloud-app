package com.tikeyc.product.exception;

import com.tikeyc.common.ResponseMessage;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice // 全局异常处理，统一处理所有控制器的异常
public class GlobalExceptionHandlerAdvice {

    private final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandlerAdvice.class);

    // 注意: 必须返回非 2xx 的 HTTP 状态码, 否则 Feign 会把错误信息当成正常响应,
    // 调用方的 fallbackFactory 永远不会触发
    @ExceptionHandler(Exception.class) // 处理所有异常
    public ResponseEntity<ResponseMessage> handleException(Exception e, HttpServletRequest request) {
        logger.info("请求地址：" + request.getRequestURL().toString());
        logger.error("异常信息：" + e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ResponseMessage.fail("服务器内部错误"));
    }

    @ExceptionHandler(IllegalArgumentException.class) // 处理参数异常
    public ResponseEntity<ResponseMessage> handleIllegalArgumentException(IllegalArgumentException e, HttpServletRequest request) {
        logger.info("请求地址：" + request.getRequestURL().toString());
        logger.error("异常信息：" + e.getMessage());
        return ResponseEntity.badRequest().body(ResponseMessage.fail("参数异常"));
    }

    @ExceptionHandler(CustomException.class) // 处理所有异常
    public ResponseEntity<ResponseMessage> handleCustomException(CustomException e, HttpServletRequest request) {
        logger.info("请求地址：" + request.getRequestURL().toString());
        logger.error("异常信息：" + e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ResponseMessage.fail(e.getMessage()));
    }
}
