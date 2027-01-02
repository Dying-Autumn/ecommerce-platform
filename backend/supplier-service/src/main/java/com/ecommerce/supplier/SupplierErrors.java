package com.ecommerce.supplier;

import com.ecommerce.common.ApiResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * 供应商模块统一异常出口，写法对齐 user-service 的 CustomerErrors。
 */
@RestControllerAdvice(basePackageClasses = SupplierModuleMarker.class)
class SupplierErrors {
    static void check(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    static void notFound(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    static void conflict(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException e) {
        int code = e.getStatusCode().value();
        return ResponseEntity.status(code).body(ApiResponse.error(code, e.getReason()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<?> badInput(IllegalArgumentException e) {
        return ResponseEntity.status(400).body(ApiResponse.error(400, e.getMessage()));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<?> stateConflict(IllegalStateException e) {
        return ResponseEntity.status(409).body(ApiResponse.error(409, e.getMessage()));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> duplicate() {
        return ResponseEntity.status(409).body(ApiResponse.error(409, "SKU 编码或商品名称已存在"));
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> dataError(DataAccessException e) {
        org.slf4j.LoggerFactory.getLogger(SupplierErrors.class).error("供应商数据访问失败: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(503).body(ApiResponse.error(503, "数据服务暂不可用，请检查数据库迁移或稍后重试"));
    }
}
