package vn.nitrogen.platform.security;

import java.io.Serial;
import java.io.Serializable;

public record NitrogenUnprovisionedPrincipal(String issuer, String subject) implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;
}
