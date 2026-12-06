package com.olalla.plantplan.service;

import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.MailSendException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

final class ResendMailSender {
    private static final String SEND_URL = "https://api.resend.com/emails";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final String apiKey;
    private final RestClient client;

    ResendMailSender(String apiKey) {
        this(apiKey, createClient());
    }

    ResendMailSender(String apiKey, RestClient client) {
        this.apiKey = apiKey;
        this.client = client;
    }

    void send(String from, String to, String subject, String text) {
        if (apiKey.isBlank()) {
            throw new MailSendException("Resend is not configured");
        }
        try {
            client.post()
                    .uri(SEND_URL)
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new Email(from, List.of(to), subject, text))
                    .retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), (request, response) -> {
                        throw new MailSendException("Resend did not accept the email");
                    })
                    .toBodilessEntity();
        } catch (RestClientException failure) {
            throw new MailSendException("Could not reach Resend");
        }
    }

    private static RestClient createClient() {
        var httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(TIMEOUT);
        return RestClient.builder().requestFactory(requestFactory).build();
    }

    private record Email(String from, List<String> to, String subject, String text) {}
}
