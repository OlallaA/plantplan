package com.olalla.plantplan.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class ResendMailSenderTests {
    private static final String FROM = "PlantPlan <noreply@example.test>";
    private static final String TO = "recipient@example.test";
    private static final String SUBJECT = "Confirma o teu novo correo";
    private static final String LINK = "https://plantplan.example.test/confirmar-correo#sample";
    private static final String SEND_URL = "https://api.resend.com/emails";

    private MockRestServiceServer server;
    private RestClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = builder.build();
    }

    @Test
    void sendsPlainTextAndTheConfirmationLinkViaHttps() {
        server.expect(requestTo(SEND_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer fixture-key"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"from":"PlantPlan <noreply@example.test>","to":["recipient@example.test"],
                         "subject":"Confirma o teu novo correo",
                         "text":"https://plantplan.example.test/confirmar-correo#sample"}
                        """))
                .andRespond(withStatus(HttpStatus.OK));

        new ResendMailSender("fixture-key", client).send(FROM, TO, SUBJECT, LINK);

        server.verify();
    }

    @Test
    void reportsRejectedDeliveryAsAMailFailure() {
        server.expect(requestTo(SEND_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThrows(MailSendException.class, () -> new ResendMailSender("fixture-key", client)
                .send(FROM, TO, SUBJECT, LINK));

        server.verify();
    }

    @Test
    void doesNotCallTheProviderWithoutAKey() {
        assertThrows(MailSendException.class, () -> new ResendMailSender("", client)
                .send(FROM, TO, SUBJECT, LINK));

        server.verify();
    }
}
