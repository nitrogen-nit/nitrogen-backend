/**
 * Module Email — gửi email theo event của service khác (chào mừng, xác minh,
 * thông báo kết quả).
 *
 * <p>Chưa có code nghiệp vụ: consumer {@code learner.user-provisioned.v1}, template
 * và SMTP đến ở NIT-160; client credentials, retry và DLQ ở NIT-161. Module không
 * lưu email người nhận: địa chỉ được hỏi từ learner qua API {@code /internal} lúc gửi.
 *
 * <p>{@code allowedDependencies} bắt đầu ở mức tối thiểu: chỉ hạ tầng dùng
 * chung. Cần gọi module khác thì phải khai báo tường minh ở đây.
 *
 * <p>Sở hữu PostgreSQL schema {@code email}.
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"common", "platform"},
        displayName = "Email")
package vn.nitrogen.email;
