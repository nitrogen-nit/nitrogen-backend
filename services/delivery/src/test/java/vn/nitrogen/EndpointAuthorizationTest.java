package vn.nitrogen;

import java.util.Map;
import nitrogen.testing.support.AbstractReplicaEndpointAuthorizationTest;
import nitrogen.testing.support.EndpointAccess;

class EndpointAuthorizationTest extends AbstractReplicaEndpointAuthorizationTest {

    @Override
    protected Map<String, EndpointAccess> endpoints() {
        return Map.of(
                "POST /api/v1/practice-attempts", EndpointAccess.AUTHENTICATED,
                "GET /api/v1/practice-attempts", EndpointAccess.AUTHENTICATED,
                "GET /api/v1/practice-attempts/{attemptId}", EndpointAccess.AUTHENTICATED);
    }
}
