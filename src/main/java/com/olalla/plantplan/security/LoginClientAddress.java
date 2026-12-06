package com.olalla.plantplan.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

@Component
public class LoginClientAddress {
    static final String PROXY_HEADER = "X-PlantPlan-Client-IP";
    private static final Pattern IP_LITERAL = Pattern.compile("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}|[0-9a-fA-F.]*:[0-9a-fA-F:.]+");

    private final boolean trustedProxy;

    public LoginClientAddress(@Value("${plantplan.login.trusted-proxy:false}") boolean trustedProxy) {
        this.trustedProxy = trustedProxy;
    }

    public String resolve(HttpServletRequest request) {
        String proxyAddress = trustedProxy ? request.getHeader(PROXY_HEADER) : null;
        if (proxyAddress != null && proxyAddress.length() <= 45 && IP_LITERAL.matcher(proxyAddress).matches()) {
            try {
                return InetAddress.getByName(proxyAddress).getHostAddress();
            } catch (UnknownHostException ignored) {
                // A malformed IP literal is handled like a missing proxy header.
            }
        }
        return request.getRemoteAddr();
    }
}
