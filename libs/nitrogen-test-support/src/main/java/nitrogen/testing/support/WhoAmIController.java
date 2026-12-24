package nitrogen.testing.support;

import java.security.Principal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoint cần đăng nhập, trả tên principal, cho service chưa có endpoint nào. Nạp bằng {@code @Import}. */
@RestController
public class WhoAmIController {

    public static final String PATH = "/api/v1/test/who-am-i";

    @GetMapping(PATH)
    String whoAmI(Principal principal) {
        return principal.getName();
    }
}
