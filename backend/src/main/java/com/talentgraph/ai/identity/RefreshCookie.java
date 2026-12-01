package com.talentgraph.ai.identity;

import com.talentgraph.ai.shared.config.AppProperties;
import com.talentgraph.ai.shared.api.*;
import jakarta.servlet.http.*;
import java.net.URI;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
class RefreshCookie {
    static final String PATH = "/api/v1/auth/sessions/refresh";
    private final List<String> origins;
    private final boolean secure;
    private final Clock clock;

    RefreshCookie(AppProperties cors, @Value("${app.auth.cookie-mode:secure}") String mode, Clock clock) {
        origins = cors.allowedOrigins();
        secure = mode.equals("secure");
        if (!secure && (!mode.equals("local-http") || origins.stream().anyMatch(o ->
                !o.matches("http://(?:localhost|127[.]0[.]0[.]1)(?::[0-9]{1,5})?"))))
            throw new IllegalStateException("Invalid refresh cookie mode or origin");
        this.clock = clock;
    }

    void requireOrigin(HttpServletRequest req) {
        String origin = req.getHeader("Origin");
        if (origin == null && req.getHeader("Referer") != null) {
            try {
                URI uri = URI.create(req.getHeader("Referer"));
                if (uri.getHost()!=null && uri.getRawUserInfo()==null) origin=uri.getScheme()+"://"+uri.getRawAuthority();
            } catch (IllegalArgumentException ignored) { /* rejected below */ }
        }
        if (origin==null || origin.equals("null") || !origins.contains(origin)) throw new ApiException(ApiErrorCode.ROLE_DENIED,null);
    }

    private String name() { return secure ? "tg_refresh" : "tg_dev_refresh"; }

    String extract(HttpServletRequest req) {
        if (req.getCookies()==null) return null;
        String found=null;
        for (var cookie:req.getCookies()) if (name().equals(cookie.getName())) {
            if (found!=null) throw AccessTokens.denied();
            found=cookie.getValue();
        }
        return found;
    }

    void set(HttpServletResponse res, String value, Instant deadline) {
        long seconds = deadline==null ? 0 : Math.max(0,Duration.between(clock.instant(),deadline).getSeconds());
        res.addHeader("Set-Cookie",ResponseCookie.from(name(),value).httpOnly(true).secure(secure)
                .sameSite("Strict").path(PATH).maxAge(seconds).build().toString());
    }
}
