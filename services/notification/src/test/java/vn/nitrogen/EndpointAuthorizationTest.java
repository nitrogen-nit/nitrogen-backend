package vn.nitrogen;

import java.util.Map;
import nitrogen.testing.probe.AccessProbeController;
import nitrogen.testing.support.AbstractReplicaEndpointAuthorizationTest;
import nitrogen.testing.support.EndpointAccess;
import org.springframework.context.annotation.Import;

/** Notification chưa có API; {@link AccessProbeController} chứng minh service này đã áp dụng các nhóm quyền. */
@Import(AccessProbeController.class)
class EndpointAuthorizationTest extends AbstractReplicaEndpointAuthorizationTest {

    @Override
    protected Map<String, EndpointAccess> endpoints() {
        return Map.of(
                "GET /test/authenticated", EndpointAccess.AUTHENTICATED,
                "GET /test/teacher", EndpointAccess.TEACHER,
                "GET /test/admin", EndpointAccess.ADMIN);
    }
}
