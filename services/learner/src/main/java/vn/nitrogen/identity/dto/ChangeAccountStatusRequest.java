package vn.nitrogen.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param reason lưu vào audit; không ghi dữ liệu nhạy cảm */
public record ChangeAccountStatusRequest(@NotBlank @Size(max = 500) String reason) {
}
