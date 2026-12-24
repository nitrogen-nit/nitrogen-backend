package architecture.fixture.bad.endpointaccess.alpha.web;

import architecture.fixture.access.MemberEndpoint;
import architecture.fixture.access.OpenEndpoint;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UnclearAccessController {

    @GetMapping("/missing")
    public String missing() {
        return "";
    }

    @OpenEndpoint
    @MemberEndpoint
    @GetMapping("/duplicate")
    public String duplicate() {
        return "";
    }

    @RolesAllowed("ADMIN")
    @GetMapping("/custom")
    public String custom() {
        return "";
    }

    @MemberEndpoint
    @GetMapping("/correct")
    public String correct() {
        return "";
    }
}
