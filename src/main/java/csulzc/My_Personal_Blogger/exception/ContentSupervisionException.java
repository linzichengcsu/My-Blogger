package csulzc.My_Personal_Blogger.exception;

import csulzc.My_Personal_Blogger.service.infrastructure.ContentSupervisionService.SupervisionResult;

/**
 * 内容审查未通过时抛出，由 GlobalExceptionHandler 映射为 422。
 */
public class ContentSupervisionException extends RuntimeException {

    private final SupervisionResult result;

    public ContentSupervisionException(SupervisionResult result) {
        super(result.getSummary());
        this.result = result;
    }

    public SupervisionResult getResult() {
        return result;
    }
}
