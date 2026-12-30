package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestControllerAdvice(basePackageClasses = UserModuleMarker.class)
class CustomerErrors {
    static void check(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException e) {
        int code = e.getStatusCode().value();
        return ResponseEntity.status(code).body(ApiResponse.error(code, e.getReason()));
    }

    @ExceptionHandler(SecurityException.class)
    ResponseEntity<?> forbidden() {
        return ResponseEntity.status(403).body(ApiResponse.error(403,"没有执行此操作的权限"));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<?> duplicate() {
        return ResponseEntity.status(409).body(ApiResponse.error(409, "用户名或邮箱已被使用"));
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> dataError(DataAccessException e) {
        org.slf4j.LoggerFactory.getLogger(CustomerErrors.class).error("用户数据访问失败: {}", e.getClass().getSimpleName());
        return ResponseEntity.status(503).body(ApiResponse.error(503, "数据服务暂不可用，请检查数据库迁移或稍后重试"));
    }
}
