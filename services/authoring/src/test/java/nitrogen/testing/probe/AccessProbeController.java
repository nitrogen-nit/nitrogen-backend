package nitrogen.testing.probe;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.nitrogen.platform.security.access.AdminEndpoint;
import vn.nitrogen.platform.security.access.AuthenticatedEndpoint;
import vn.nitrogen.platform.security.access.TeacherEndpoint;

/** Chỉ có trong test. Nằm ngoài {@code vn.nitrogen} để component scan của test khác không nạp. */
@RestController
public class AccessProbeController {

    @AuthenticatedEndpoint
    @GetMapping("/test/authenticated")
    public String authenticated() {
        return "ok";
    }

    @TeacherEndpoint
    @GetMapping("/test/teacher")
    public String teacher() {
        return "ok";
    }

    @AdminEndpoint
    @GetMapping("/test/admin")
    public String admin() {
        return "ok";
    }
}
