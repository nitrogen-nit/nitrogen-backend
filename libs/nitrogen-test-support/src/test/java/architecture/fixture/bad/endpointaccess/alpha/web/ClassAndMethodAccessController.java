package architecture.fixture.bad.endpointaccess.alpha.web;

import architecture.fixture.access.MemberEndpoint;
import architecture.fixture.access.OpenEndpoint;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@MemberEndpoint
public class ClassAndMethodAccessController {

    @OpenEndpoint
    @GetMapping("/overridden")
    public String overridden() {
        return "";
    }

    @GetMapping("/inherited")
    public String inherited() {
        return "";
    }
}
