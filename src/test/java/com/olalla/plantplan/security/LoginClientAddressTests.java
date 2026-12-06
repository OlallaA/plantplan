package com.olalla.plantplan.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LoginClientAddressTests {
    @Test
    void ignoresClientSuppliedHeadersWithoutAnExplicitlyTrustedProxy() {
        assertEquals("172.20.0.7", new LoginClientAddress(false).resolve(request("203.0.113.8")));
    }

    @Test
    void separatesClientsBehindATrustedProxy() {
        var addresses = new LoginClientAddress(true);
        assertEquals("203.0.113.8", addresses.resolve(request("203.0.113.8")));
        assertEquals("203.0.113.9", addresses.resolve(request("203.0.113.9")));
        assertEquals(addresses.resolve(request("2001:DB8::9")), addresses.resolve(request("2001:db8:0:0::9")));
    }

    @Test
    void fallsBackToPeerForMalformedOrMissingAddresses() {
        var addresses = new LoginClientAddress(true);
        for (String value : new String[]{null, "not-an-address.test", "999.1.1.1", "192.0.2.1, 203.0.113.8"}) {
            assertEquals("172.20.0.7", addresses.resolve(request(value)));
        }
    }

    private MockHttpServletRequest request(String value) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("172.20.0.7");
        request.addHeader("X-Forwarded-For", "198.51.100.10");
        if (value != null) {
            request.addHeader(LoginClientAddress.PROXY_HEADER, value);
        }
        return request;
    }
}
