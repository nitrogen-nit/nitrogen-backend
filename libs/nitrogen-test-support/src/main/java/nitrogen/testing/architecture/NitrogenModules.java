package nitrogen.testing.architecture;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class NitrogenModules {

    public static final String ROOT_PACKAGE = "vn.nitrogen";

    public static final List<String> BUSINESS_MODULE_NAMES = List.of(
            "identity",
            "curriculum",
            "chemistry",
            "content",
            "assessment",
            "examination",
            "practice",
            "replica",
            "progress",
            "flashcard",
            "simulation",
            "email",
            "integration",
            "administration");

    public static final Set<String> OPEN_MODULE_NAMES = Set.of("common", "platform");

    /**
     * Module nghiệp vụ của từng service (ADR 0004). Mỗi service có database riêng,
     * nên schema của module thuộc service khác không được xuất hiện trong migration
     * của service này — kể cả dưới dạng {@code REFERENCES}.
     *
     * <p>{@code integration} không nằm trong bảng: nó đi kèm thư viện
     * {@code nitrogen-platform} và có mặt trong database của mọi service. {@code replica} đến từ
     * thư viện {@code nitrogen-account-replica}, mỗi service nhúng nó có một bản riêng.
     */
    public static final Map<String, List<String>> SERVICE_MODULES = Map.of(
            "learner", List.of("identity", "administration", "progress", "flashcard"),
            "authoring", List.of("curriculum", "chemistry", "content", "assessment", "examination", "simulation", "replica"),
            "delivery", List.of("practice", "replica"),
            "notification", List.of("email", "replica"));

    private NitrogenModules() {}

    /** Module nghiệp vụ mà migration của {@code serviceName} được phép sở hữu. */
    public static List<String> modulesOf(String serviceName) {
        List<String> modules = SERVICE_MODULES.get(serviceName);
        if (modules == null) {
            throw new IllegalArgumentException("Unknown service: " + serviceName);
        }
        return modules;
    }

    public static Optional<String> businessModuleNameOf(String packageName) {
        return BUSINESS_MODULE_NAMES.stream()
                .filter(module -> isInsidePackage(packageName, ROOT_PACKAGE + "." + module))
                .findFirst();
    }

    public static boolean isBusinessModulePackage(String packageName) {
        return businessModuleNameOf(packageName).isPresent();
    }

    public static boolean isOpenModulePackage(String packageName) {
        return OPEN_MODULE_NAMES.stream()
                .anyMatch(module -> isInsidePackage(packageName, ROOT_PACKAGE + "." + module));
    }

    public static boolean isInsidePackage(String candidatePackage, String packagePrefix) {
        return candidatePackage.equals(packagePrefix) || candidatePackage.startsWith(packagePrefix + ".");
    }
}
