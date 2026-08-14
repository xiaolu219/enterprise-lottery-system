package com.example.lotterysystem.controller.handler;

import com.example.lotterysystem.common.errorcode.GlobalErrorCodeConstants;
import com.example.lotterysystem.common.exception.ControllerException;
import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.pojo.CommonResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;


/**
 * @author: yibo
 */
@RestControllerAdvice  // 可以捕获全局抛得异常
public class GlobalExceptionHandler {

    private final static Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);


    @ExceptionHandler(value = ServiceException.class)
    public CommonResult<?> serviceException(ServiceException e) {
        // 打错误日志
        logger.error("serviceException:", e);
        // 构造错误结果
        String msg = e.getMessage() != null ? e.getMessage() : "业务异常";
        return CommonResult.error(
                GlobalErrorCodeConstants.INTERNAL_SERVER_ERROR.getCode(),
                msg);
    }

    @ExceptionHandler(value = ControllerException.class)
    public CommonResult<?> controllerException(ControllerException e) {
        // 打错误日志
        logger.error("controllerException:", e);
        // 构造错误结果
        String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
        return CommonResult.error(
                GlobalErrorCodeConstants.INTERNAL_SERVER_ERROR.getCode(),
                msg);
    }

    @ExceptionHandler(value = ResponseStatusException.class)
    public ResponseEntity<CommonResult<?>> responseStatusException(
            ResponseStatusException e) {

        logger.warn("ResponseStatusException: status={}, reason={}",
                e.getStatusCode(), e.getReason());

        return ResponseEntity
                .status(e.getStatusCode())
                .body(CommonResult.error(
                        e.getStatusCode().value(),
                        e.getReason() != null ? e.getReason() : ""));
    }

    @ExceptionHandler(value = NoResourceFoundException.class)
    public ResponseEntity<CommonResult<?>> noResourceFoundException(
            NoResourceFoundException e) {

        logger.warn("NoResourceFound: {}", e.getMessage());

        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(CommonResult.error(
                        HttpStatus.NOT_FOUND.value(),
                        "资源不存在"));
    }

    @ExceptionHandler(value = Exception.class)
    public CommonResult<?> exception(Exception e) {
        // 打错误日志
        logger.error("服务异常:", e);
        // 构造错误结果
        return CommonResult.error(
                GlobalErrorCodeConstants.INTERNAL_SERVER_ERROR.getCode(),
                e.getMessage());
    }


}
