package com.talentgraph.ai.shared.web;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientAddressResolverTest {

    private final ClientAddressResolver resolver = new ClientAddressResolver(
        "10.2.0.0/16,2001:db8:1::/48",
        "none"
    );

    private MockHttpServletRequest request(String peer, String... forwarded) {
        var req = new MockHttpServletRequest();
        req.setRemoteAddr(peer);
        for (String line : forwarded) req.addHeader("X-Forwarded-For", line);
        return req;
    }

    @Test
    void joinsEveryFieldInWireOrderAndStopsAtFirstUntrustedHop() {
        var req = request("10.2.1.1", "192.0.2.11,10.2.1.2", "198.51.100.3, 2001:db8:1::c", "10.2.2.2");
        assertThat(resolver.clientAddress(req)).isEqualTo("198.51.100.3");
        assertThat(resolver.clientAddress(request("10.2.1.1", "192.0.2.1", "10.2.1.2"))).isEqualTo(
            "192.0.2.1"
        );
        assertThat(resolver.clientAddress(request("2001:db8:1::c", "2001:db8:2::1"))).isEqualTo(
            "2001:db8:2:0:0:0:0:1"
        );
    }

    @Test
    void ignoresUntrustedForwardingAndNeverGrantsLoopbackFromHeaders() {
        var req = request("198.51.100.1", "127.0.0.1");
        req.addHeader("X-Forwarded-Proto", "https");
        assertThat(resolver.clientAddress(req)).isEqualTo("198.51.100.1");
        assertThat(resolver.isSecureTransport(req)).isFalse();
        assertThat(resolver.directLoopback(request("10.2.1.1", "127.0.0.1"))).isFalse();
        assertThat(resolver.directLoopback(request("127.0.0.1", "198.51.100.1"))).isFalse();
        assertThat(resolver.directLoopback(request("::1"))).isTrue();
        assertThat(
            new ClientAddressResolver("", "none").clientAddress(request("10.2.1.1", "192.0.2.8"))
        ).isEqualTo("10.2.1.1");
    }

    @Test
    void refusesAmbiguousProtoEvenForSecureRequests() {
        var req = request("10.2.1.1");
        req.addHeader("X-Forwarded-Proto", "https");
        assertThat(resolver.isSecureTransport(req)).isTrue();
        req.addHeader("X-Forwarded-Proto", "https");
        assertThat(resolver.isSecureTransport(req)).isFalse();
        req.setSecure(true);
        assertThat(resolver.isSecureTransport(req)).isFalse();
        req.removeHeader("X-Forwarded-Proto");
        assertThat(resolver.isSecureTransport(req)).isTrue();
        req.addHeader("X-Forwarded-Proto", "https, http");
        assertThat(resolver.isSecureTransport(req)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(
        strings = { "host.invalid", "unknown", "10.2.0.1:80", "fe80::1%1", "[::1]", "010.2.1.1", "" }
    )
    void malformedTrustedSuffixDoesNotSelectEarlierValue(String bad) {
        assertThat(resolver.clientAddress(request("10.2.0.4", "192.0.2.2", bad))).isEqualTo("10.2.0.4");
    }

    @Test
    void boundsForwardingAndRequiresExplicitCidrs() {
        assertThat(
            resolver.clientAddress(request("10.2.0.4", "10.2.0.1,".repeat(32) + "192.0.2.1"))
        ).isEqualTo("10.2.0.4");
        assertThat(resolver.clientAddress(request("10.2.0.4", " ".repeat(2048) + "192.0.2.1"))).isEqualTo(
            "10.2.0.4"
        );
        for (var cidr : new String[] {
            "proxy.invalid/32",
            "0.0.0.0/0",
            "127.0.0.1/33",
            "::1/129",
            "::1",
            "10.1.1.1/32,",
        })
            assertThatIllegalArgumentException().isThrownBy(() -> new ClientAddressResolver(cidr, "none"));
        assertThatIllegalArgumentException().isThrownBy(() -> new ClientAddressResolver("", "framework"));
    }
}
