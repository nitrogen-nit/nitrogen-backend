package vn.nitrogen.replica.service;

import java.io.Serial;

/** Learner không trả lời được: không kết luận gì về tài khoản. */
public class LearnerUnavailableException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public LearnerUnavailableException(String message) {
        super(message);
    }

    public LearnerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
