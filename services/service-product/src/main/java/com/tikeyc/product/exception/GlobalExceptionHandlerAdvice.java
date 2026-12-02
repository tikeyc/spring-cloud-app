package com.tikeyc.product.exception;

import com.tikeyc.common.ResponseMessage;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice // 全局异常处理，统一处理所有控制器的异常
public class GlobalExceptionHandlerAdvice {

    private final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandlerAdvice.class);

    @ExceptionHandler(Exception.class) // 处理所有异常
    public ResponseMessage handleException(Exception e, HttpServletRequest request) {
        logger.info("请求地址：" + request.getRequestURL().toString());
        logger.error("异常信息：" + e.getMessage());
        return ResponseMessage.fail("服务器内部错误");
    }

    @ExceptionHandler(IllegalArgumentException.class) // 处理参数异常
    public ResponseMessage handleIllegalArgumentException(IllegalArgumentException e, HttpServletRequest request) {
        logger.info("请求地址：" + request.getRequestURL().toString());
        logger.error("异常信息：" + e.getMessage());
        return ResponseMessage.fail("参数异常");
    }

    @ExceptionHandler(CustomException.class) // 处理所有异常
    public ResponseMessage handleCustomException(CustomException e, HttpServletRequest request) {
        logger.info("请求地址：" + request.getRequestURL().toString());
        logger.error("异常信息：" + e.getMessage());
        return ResponseMessage.fail(e.getMessage());
    }
}
