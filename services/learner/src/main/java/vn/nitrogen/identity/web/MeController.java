package vn.nitrogen.identity.web;

import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.nitrogen.identity.dto.MeResponse;
import vn.nitrogen.identity.service.ProfileBootstrapService;
import vn.nitrogen.platform.security.access.ProfileBootstrapEndpoint;

@Profile("web")
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final ProfileBootstrapService profiles;

    public MeController(ProfileBootstrapService profiles) {
        this.profiles = profiles;
    }

    /** Lần đầu tạo hồ sơ; các lần sau chỉ đọc. Frontend gọi endpoint này trước mọi API khác. */
    @ProfileBootstrapEndpoint
    @GetMapping
    public MeResponse me(Authentication authentication) {
        if (!(authentication.getCredentials() instanceof Jwt jwt)) {
            throw new IllegalStateException("Authenticated user request must carry a JWT");
        }
        return profiles.bootstrap(jwt);
    }
}
