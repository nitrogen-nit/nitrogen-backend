/**
 * Module Replica — bản sao tài khoản của learner, để service nhận ra người gọi mà không hỏi
 * learner ở mỗi request.
 *
 * <p>Nằm trong thư viện riêng và được authoring, delivery, notification nhúng; mỗi service có
 * schema {@code replica}, queue và service client của chính nó, không đọc database của nhau.
 *
 * <p>Sở hữu PostgreSQL schema {@code replica}. Bản sao được ghi từ ba đường, cùng một quy tắc
 * version: event {@code core.User*}, tra cứu khi thiếu hoặc quá hạn, và backfill.
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"common", "platform"},
        displayName = "Replica")
package vn.nitrogen.replica;
