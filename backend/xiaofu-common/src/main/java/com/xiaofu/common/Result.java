package com.xiaofu.common;
import lombok.AllArgsConstructor;
import lombok.Data;
@Data @AllArgsConstructor
public class Result<T> {
    private int code;
    private String msg;
    private T data;
    public static <T> Result<T> ok(T data) { return new Result<>(1, null, data); }
    public static Result<Object> error(String message) { return new Result<>(0, message, null); }
}
