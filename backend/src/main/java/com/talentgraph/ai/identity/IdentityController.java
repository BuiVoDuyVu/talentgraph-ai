package com.talentgraph.ai.identity;

import static com.talentgraph.ai.identity.AccessTokens.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.talentgraph.ai.shared.api.*;
import jakarta.servlet.http.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class IdentityController {
    private final IdentityService identity;
    private final AccessTokens tokens;
    private final RefreshCookie cookie;
    private final RateLimits limits;
    IdentityController(IdentityService identity, AccessTokens tokens, RefreshCookie cookie, RateLimits limits) {
        this.identity=identity; this.tokens=tokens; this.cookie=cookie; this.limits=limits;
    }

    record Credentials(String login, String password) {
        static Credentials parse(JsonNode body) {
            if (!body.isObject() || body.size()!=2 || !body.path("login").isTextual() || !body.path("password").isTextual())
                throw new ApiException(ApiErrorCode.INVALID_REQUEST,null);
            return new Credentials(Passwords.login(body.get("login").textValue()),body.get("password").textValue());
        }
    }

    @PostMapping(path="/auth/registrations",consumes="application/json")
    @ResponseStatus(HttpStatus.CREATED)
    Actor register(@RequestBody JsonNode body) {
        var c=Credentials.parse(body);
        return identity.register(c.login(),c.password());
    }

    @PostMapping(path="/auth/sessions",consumes="application/json")
    Grant login(@RequestBody JsonNode body,HttpServletResponse res) {
        var c=Credentials.parse(body);
        limits.login(c.login());
        return grant(identity.login(c.login(),c.password()),res);
    }

    @PostMapping("/auth/sessions/refresh")
    Grant refresh(HttpServletRequest req,HttpServletResponse res) {
        try { return grant(identity.refresh(cookie.extract(req)),res); }
        catch (ApiException e) {
            if (e.code()==ApiErrorCode.UNAUTHENTICATED) cookie.set(res,"",null);
            throw e;
        }
    }

    private Grant grant(IdentityService.Issued issued,HttpServletResponse res) {
        var grant=tokens.issue(issued.principal(),issued.deadline());
        cookie.set(res,issued.verifier(),issued.deadline());
        return grant;
    }

    @GetMapping("/me")
    Actor me(@RequestAttribute("livePrincipal") Principal principal) { return principal.actor(); }

    @DeleteMapping("/auth/sessions/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestAttribute("livePrincipal") Principal principal,HttpServletResponse res) {
        identity.logout(principal);
        cookie.set(res,"",null);
    }
}
