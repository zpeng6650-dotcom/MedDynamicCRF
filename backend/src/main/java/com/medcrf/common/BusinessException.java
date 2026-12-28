package com.medcrf.common;

import java.util.Collections;
import java.util.List;

/**
 * 业务异常类，用于携带明确的中文错误提示与可选的字段校验明细列表。
 */
public class BusinessException extends RuntimeException {

    private final int code;
    private final List<String> details;

    public BusinessException(String message) {
        this(400, message, Collections.emptyList());
    }

    public BusinessException(int code, String message) {
        this(code, message, Collections.emptyList());
    }

    public BusinessException(int code, String message, List<String> details) {
        super(message);
        this.code = code;
        this.details = details == null ? Collections.emptyList() : details;
    }

    public int getCode() {
        return code;
    }

    public List<String> getDetails() {
        return details;
    }
}
