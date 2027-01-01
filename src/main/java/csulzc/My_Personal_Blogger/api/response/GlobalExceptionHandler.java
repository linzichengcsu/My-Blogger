package csulzc.My_Personal_Blogger.api.response;

import csulzc.My_Personal_Blogger.exception.ContentSupervisionException;
import csulzc.My_Personal_Blogger.service.infrastructure.ContentSupervisionService.SupervisionResult;
import jakarta.persistence.OptimisticLockException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<Result<Void>> handleEntityNotFoundException(EntityNotFoundException e) {
        log.warn("资源未找到: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.error(404, e.getMessage() != null ? e.getMessage() : "资源不存在"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Void>> handleIllegalArgumentException(IllegalArgumentException e) {
        log.warn("参数错误: {}", e.getMessage());
        return ResponseEntity.badRequest()
                .body(Result.error(400, e.getMessage()));
    }

    /**
     * 内容审查未通过：请求本身语法合法，但内容违反内容安全策略，返回 422 Unprocessable Entity。
     * 响应 data 中附带处置动作、风险分与违规明细，便于前端定位与提示。
     */
    @ExceptionHandler(ContentSupervisionException.class)
    public ResponseEntity<Result<Map<String, Object>>> handleContentSupervisionException(
            ContentSupervisionException e) {
        SupervisionResult result = e.getResult();
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("action", result.getAction());
        details.put("riskScore", result.getRiskScore());
        details.put("violations", result.getViolations());

        log.warn("内容审查未通过: field={}, action={}, score={}",
                result.getFieldType(), result.getAction(), result.getRiskScore());
        return ResponseEntity.status(422)
                .body(Result.error(422, e.getMessage(), details));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Map<String, String>>> handleValidationException(MethodArgumentNotValidException e) {
        Map<String, String> errors = new HashMap<>();
        e.getBindingResult().getAllErrors().forEach(error -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });

        log.warn("参数验证失败: {}", errors);
        return ResponseEntity.badRequest()
                .body(Result.error(400, "参数验证失败", errors));
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<Result<Map<String, String>>> handleBindException(BindException e) {
        Map<String, String> errors = new HashMap<>();
        e.getBindingResult().getAllErrors().forEach(error -> {
            String fieldName = ((FieldError) error).getField();
            String errorMessage = error.getDefaultMessage();
            errors.put(fieldName, errorMessage);
        });

        log.warn("参数绑定失败: {}", errors);
        return ResponseEntity.badRequest()
                .body(Result.error(400, "参数绑定失败", errors));
    }

    /**
     * 控制器方法参数（@PathVariable / @RequestParam / @Valid @RequestBody）校验失败。
     * Spring Framework 6.1+ 内置方法校验会抛出该异常，必须显式处理为 400，
     * 否则会被兜底的 RuntimeException 处理器转成 500。
     *
     * <p>当方法参数上直接声明了约束注解时，方法校验会覆盖参数级校验，
     * 连 {@code @Valid @RequestBody} 的嵌套约束也走这里。为与
     * {@link MethodArgumentNotValidException} 保持一致的响应契约，
     * 请求体字段错误统一返回「参数验证失败」+ 字段错误 map。</p>
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Result<Map<String, String>>> handleHandlerMethodValidationException(
            HandlerMethodValidationException e) {
        Map<String, String> bodyErrors = new LinkedHashMap<>();
        List<String> parameterMessages = new ArrayList<>();

        for (ParameterValidationResult result : e.getParameterValidationResults()) {
            MethodParameter methodParameter = result.getMethodParameter();
            boolean isRequestBody = methodParameter != null
                    && methodParameter.hasParameterAnnotation(RequestBody.class);
            for (MessageSourceResolvable resolvable : result.getResolvableErrors()) {
                String message = resolvable.getDefaultMessage();
                if (isRequestBody) {
                    String field = resolvable instanceof FieldError fieldError
                            ? fieldError.getField()
                            : (methodParameter.getParameterName() != null
                                    ? methodParameter.getParameterName() : "body");
                    bodyErrors.put(field, message);
                } else if (message != null && !message.isBlank()) {
                    parameterMessages.add(message);
                }
            }
        }

        if (!bodyErrors.isEmpty()) {
            log.warn("参数验证失败: {}", bodyErrors);
            return ResponseEntity.badRequest()
                    .body(Result.error(400, "参数验证失败", bodyErrors));
        }

        String message = parameterMessages.stream().findFirst().orElse("参数验证失败");
        log.warn("参数验证失败: {}", message);
        return ResponseEntity.badRequest()
                .body(Result.error(400, message));
    }

    /**
     * 类级 @Validated 触发的方法校验失败（与上面的内置校验互为兜底）。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolationException(ConstraintViolationException e) {
        String message = e.getConstraintViolations().stream()
                .map(violation -> violation.getMessage())
                .filter(msg -> msg != null && !msg.isBlank())
                .findFirst()
                .orElse("参数验证失败");
        log.warn("参数验证失败: {}", message);
        return ResponseEntity.badRequest()
                .body(Result.error(400, message));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<Void>> handleMissingServletRequestParameter(MissingServletRequestParameterException e) {
        String message = "缺少必要参数: " + e.getParameterName();
        log.warn("缺少请求参数: {}", e.getParameterName());
        return ResponseEntity.badRequest()
                .body(Result.error(400, message));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<Void>> handleTypeMismatchException(MethodArgumentTypeMismatchException e) {
        String message = String.format("参数 '%s' 的值 '%s' 无效，期望类型为 %s",
                e.getName(), e.getValue(), e.getRequiredType() != null ? e.getRequiredType().getSimpleName() : "未知");
        log.warn("参数类型不匹配: {}", message);
        return ResponseEntity.badRequest()
                .body(Result.error(400, message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<Void>> handleHttpMessageNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return ResponseEntity.badRequest()
                .body(Result.error(400, "请求体格式错误，请检查 JSON 或字段取值"));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Result<Void>> handleSecurityException(SecurityException e) {
        log.warn("安全异常: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(403, e.getMessage() != null ? e.getMessage() : "没有权限访问"));
    }

    @ExceptionHandler(csulzc.My_Personal_Blogger.exception.TooManyRequestsException.class)
    public ResponseEntity<Result<Void>> handleTooManyRequestsException(csulzc.My_Personal_Blogger.exception.TooManyRequestsException e) {
        log.warn("触发访问频率限制: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Result.error(429, e.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Result<Void>> handleAccessDeniedException(AccessDeniedException e) {
        log.warn("权限不足: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.error(403, "没有权限访问该资源"));
    }

    @ExceptionHandler({OptimisticLockException.class, OptimisticLockingFailureException.class})
    public ResponseEntity<Result<Void>> handleOptimisticLockException(Exception e) {
        log.warn("乐观锁冲突: 数据已被其他用户修改，请刷新后重试 - {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Result.error(409, "数据已被其他用户修改，请刷新后重试"));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Result<Void>> handleRuntimeException(RuntimeException e) {
        log.error("运行时异常: ", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.error(500, "服务器内部错误: " + e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleException(Exception e) {
        log.error("系统异常: ", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.error(500, "系统异常，请联系管理员"));
    }

    @ExceptionHandler(TransactionTimedOutException.class)
    public ResponseEntity<Result<Void>> handleTransactionTimedOutException(TransactionTimedOutException e) {
        log.error("事务超时: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Result.error(503, "操作超时，请稍后重试"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Void>> handleNoResourceFound(NoResourceFoundException e) {
        log.warn("接口不存在: {} {}", e.getHttpMethod(), e.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.error(404, "请求的接口不存在: " + e.getResourcePath()));
    }
}
