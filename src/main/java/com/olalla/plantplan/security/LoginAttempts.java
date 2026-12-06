package com.olalla.plantplan.security;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class LoginAttempts {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final int MAX_ENTRIES = 10_000;
    private static final int MAX_PER_ACCOUNT = 8;
    private static final int MAX_PER_ADDRESS = 180;

    private final Map<String, Window> attempts = new HashMap<>();
    private Instant nextCleanup = Instant.EPOCH;

    public synchronized void record(String address, String email) {
        Instant now = Instant.now();
        if (!now.isBefore(nextCleanup)) {
            attempts.values().removeIf(window -> !now.isBefore(window.endsAt()));
            nextCleanup = now.plus(Duration.ofMinutes(1));
        }
        String byAddress = "ip:" + address;
        String byAccount = "account:" + email.strip().toLowerCase(Locale.ROOT);
        Window addressWindow = currentWindow(byAddress, now);
        Window accountWindow = currentWindow(byAccount, now);
        int newEntries = (attempts.containsKey(byAddress) ? 0 : 1) + (attempts.containsKey(byAccount) ? 0 : 1);
        if (addressWindow.count() >= MAX_PER_ADDRESS || accountWindow.count() >= MAX_PER_ACCOUNT
                || attempts.size() + newEntries > MAX_ENTRIES) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
        attempts.put(byAddress, addressWindow.increment());
        attempts.put(byAccount, accountWindow.increment());
    }

    private Window currentWindow(String key, Instant now) {
        Window existing = attempts.get(key);
        return existing != null && now.isBefore(existing.endsAt()) ? existing : new Window(0, now.plus(WINDOW));
    }

    private record Window(int count, Instant endsAt) {
        Window increment() {
            return new Window(count + 1, endsAt);
        }
    }
}
