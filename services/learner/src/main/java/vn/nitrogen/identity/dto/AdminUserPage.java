package vn.nitrogen.identity.dto;

import java.util.List;

public record AdminUserPage(List<AdminUserSummary> items, int page, int size, long totalItems) {
}
