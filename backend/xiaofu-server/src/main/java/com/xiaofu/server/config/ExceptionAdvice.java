package com.xiaofu.server.config;
import com.xiaofu.common.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
@RestControllerAdvice @Slf4j
public class ExceptionAdvice {
    @ExceptionHandler(ServiceBusyException.class) public ResponseEntity<Result<Object>> loginBusy(ServiceBusyException e){return ResponseEntity.status(429).header("Retry-After","1").body(Result.error(e.getMessage()));}
    @ExceptionHandler({CannotAcquireLockException.class,QueryTimeoutException.class,CannotGetJdbcConnectionException.class})
    public ResponseEntity<Result<Object>> databaseBusy(Exception e){return ResponseEntity.status(503).header("Retry-After","1").body(Result.error("服务繁忙，请稍后重试"));}
    @ExceptionHandler(BusinessException.class) public Result<Object> business(BusinessException e){return Result.error(e.getMessage());}
    @ExceptionHandler({IllegalArgumentException.class,HttpMessageNotReadableException.class}) public Result<Object> invalid(Exception e){return Result.error("请求参数格式不正确");}
    @ExceptionHandler(DataIntegrityViolationException.class) public Result<Object> conflict(Exception e){return Result.error("数据冲突，请刷新后重试");}
    @ExceptionHandler(MaxUploadSizeExceededException.class) public Result<Object> upload(Exception e){return Result.error("图片不能超过5MB");}
    @ExceptionHandler(Exception.class) public Result<Object> other(Exception e){log.error("Unhandled request failure",e);return Result.error("服务暂时不可用，请稍后重试");}
}
