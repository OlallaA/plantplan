package com.olalla.plantplan.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.MailSendException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

final class ResendMailSender {
    private static final Logger LOGGER = LoggerFactory.getLogger(ResendMailSender.class);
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
            LOGGER.warn("Email change is set to use Resend but no API key is configured");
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
                        LOGGER.warn("Resend rejected an email-change request with HTTP {}", response.getStatusCode().value());
                        throw new MailSendException("Resend did not accept the email");
                    })
                    .toBodilessEntity();
        } catch (RestClientException failure) {
            LOGGER.warn("Could not complete the email-change request to Resend ({})",
                    failure.getMostSpecificCause().getClass().getSimpleName());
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
