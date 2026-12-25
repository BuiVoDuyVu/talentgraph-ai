package com.talentgraph.ai.shared.web;

import io.netty.util.NetUtil;
import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

@Component
public final class ClientAddressResolver {

    private static final int MAX_HOPS = 32;
    private static final int MAX_LENGTH = 2048;
    private final List<IpAddressMatcher> proxies;

    public ClientAddressResolver(
        @Value("${app.security.trusted-proxies:${TRUSTED_PROXIES:}}") String trusted,
        @Value("${server.forward-headers-strategy:none}") String strategy
    ) {
        if (!"none".equalsIgnoreCase(strategy)) throw new IllegalArgumentException("Raw transport required");
        proxies = trusted.isBlank()
            ? List.of()
            : Arrays.stream(trusted.split(",", -1))
                .map(String::trim)
                .map(ClientAddressResolver::network)
                .toList();
    }

    private static IpAddressMatcher network(String cidr) {
        var parts = cidr.split("/", -1);
        var address = literal(parts[0]);
        if (
            parts.length != 2 || address == null || !parts[1].matches("[1-9][0-9]{0,2}")
        ) throw new IllegalArgumentException("Expected explicit proxy CIDR");
        int prefix = Integer.parseInt(parts[1]);
        if (prefix > address.getAddress().length * 8) throw new IllegalArgumentException(
            "Invalid proxy prefix"
        );
        return new IpAddressMatcher(address.getHostAddress() + "/" + prefix);
    }

    private static InetAddress literal(String value) {
        if (value == null || value.length() > 45 || !value.matches("[0-9a-fA-F:.]+")) return null;
        byte[] bytes = NetUtil.createByteArrayFromIpAddressString(value);
        if (bytes == null) return null;
        try {
            InetAddress address = InetAddress.getByAddress(bytes);
            if (bytes.length == 4 && !value.equals(address.getHostAddress())) return null;
            return address;
        } catch (UnknownHostException invalid) {
            return null;
        }
    }

    private boolean trusted(InetAddress address) {
        return address != null && proxies.stream().anyMatch(cidr -> cidr.matches(address.getHostAddress()));
    }

    public boolean directLoopback(HttpServletRequest req) {
        InetAddress peer = literal(req.getRemoteAddr());
        return (
            peer != null &&
            peer.isLoopbackAddress() &&
            !trusted(peer) &&
            !req.getHeaders("X-Forwarded-For").hasMoreElements()
        );
    }

    public String clientAddress(HttpServletRequest req) {
        InetAddress peer = literal(req.getRemoteAddr());
        if (peer == null) return req.getRemoteAddr();
        if (!trusted(peer)) return peer.getHostAddress();
        List<String> hops = forwardedChain(req);
        InetAddress current = peer;
        for (int i = hops.size() - 1; i >= 0 && trusted(current); i--) {
            current = literal(hops.get(i).trim());
            if (current == null) return peer.getHostAddress();
        }
        return current.getHostAddress();
    }

    private static List<String> forwardedChain(HttpServletRequest req) {
        var headers = req.getHeaders("X-Forwarded-For");
        List<String> hops = new ArrayList<>();
        int length = 0;
        while (headers.hasMoreElements()) {
            String line = headers.nextElement();
            length += line.length() + 1;
            if (length > MAX_LENGTH) return List.of();
            hops.addAll(Arrays.asList(line.split(",", -1)));
            if (hops.size() > MAX_HOPS) return List.of();
        }
        return hops;
    }

    public boolean isSecureTransport(HttpServletRequest req) {
        var headers = req.getHeaders("X-Forwarded-Proto");
        if (!headers.hasMoreElements()) return req.isSecure();
        String value = headers.nextElement();
        if (headers.hasMoreElements() || value.contains(",")) return false;
        return (
            req.isSecure() ||
            (trusted(literal(req.getRemoteAddr())) && "https".equalsIgnoreCase(value.trim()))
        );
    }
}
