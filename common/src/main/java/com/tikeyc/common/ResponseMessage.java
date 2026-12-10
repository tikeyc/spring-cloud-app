package com.tikeyc.common;

import lombok.Data;

@Data
public class ResponseMessage<T> {
    private T data;
    private String message;
    private Integer code;

    public ResponseMessage(T data, String message, Integer code) {
        this.data = data;
        this.message = message;
        this.code = code;
    }

    public static <T> ResponseMessage<T> of(T data, String message, Integer code) {
        return new ResponseMessage<>(data, message, code);
    }

    public static <T> ResponseMessage<T> success(T data) {
        return new ResponseMessage<>(data, "success", 200);
    }

    public static <T> ResponseMessage<T> fail(String message) {
        return new ResponseMessage<>(null, message, 500);
    }
}
