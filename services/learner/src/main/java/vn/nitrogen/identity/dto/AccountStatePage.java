package vn.nitrogen.identity.dto;

import java.util.List;
import java.util.UUID;

/** @param nextCursor truyền lại vào {@code after} để đọc trang sau; {@code null} khi đã hết */
public record AccountStatePage(List<AccountState> items, UUID nextCursor) {
}
