package com.olalla.plantplan.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;

@Service
public class EmailChangeMail {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmailChangeMail.class);
    private final ObjectProvider<JavaMailSender> senderProvider;
    private final String provider;
    private final ResendMailSender resend;
    private final String senderAddress;
    private final String publicUrl;

    public EmailChangeMail(ObjectProvider<JavaMailSender> senderProvider,
                           @Value("${plantplan.email.provider:smtp}") String provider,
                           @Value("${plantplan.email.resend-api-key:}") String resendApiKey,
                           @Value("${plantplan.email.from:}") String senderAddress,
                           @Value("${plantplan.email.public-url:}") String publicUrl) {
        this.senderProvider = senderProvider;
        this.provider = provider;
        this.resend = new ResendMailSender(resendApiKey);
        this.senderAddress = senderAddress;
        this.publicUrl = publicUrl;
    }

    public void sendConfirmation(String previousEmail, String newEmail, String token, String language) {
        if (senderAddress.isBlank() || publicUrl.isBlank()) {
            LOGGER.warn("Email change is missing configuration: sender configured={}, public URL configured={}",
                    !senderAddress.isBlank(), !publicUrl.isBlank());
            throw unavailable();
        }
        String confirmationUrl = confirmationUrl(token);
        boolean spanish = "es".equals(language);
        try {
            send(newEmail, spanish ? "Confirma tu nuevo correo en PlantPlan" : "Confirma o teu novo correo en PlantPlan",
                    (spanish
                            ? "Abre este enlace y confirma el cambio de correo. El enlace caduca en 30 minutos. Si no solicitaste el cambio, ignora este mensaje."
                            : "Abre esta ligazón e confirma o cambio de correo. A ligazón caduca en 30 minutos. Se non solicitaches o cambio, ignora esta mensaxe.")
                            + "\n\n" + confirmationUrl);
        } catch (MailException failure) {
            if ("smtp".equals(provider)) {
                LOGGER.warn("Email change confirmation failed using SMTP ({})", failure.getClass().getSimpleName());
            }
            throw unavailable();
        }

        try {
            send(previousEmail, spanish ? "Cambio de correo solicitado en PlantPlan" : "Cambio de correo solicitado en PlantPlan",
                    spanish
                            ? "Se ha solicitado cambiar el correo de tu cuenta. Si no lo solicitaste, cambia tu contraseña en PlantPlan."
                            : "Solicitouse cambiar o correo da túa conta. Se non o solicitaches, cambia o teu contrasinal en PlantPlan.");
        } catch (MailException failure) {
            LOGGER.warn("Could not send the email-change notification to the previous address");
        }
    }

    private String confirmationUrl(String token) {
        try {
            URI origin = URI.create(publicUrl.strip());
            boolean local = "localhost".equals(origin.getHost()) || "127.0.0.1".equals(origin.getHost());
            if (origin.getHost() == null || origin.getUserInfo() != null || origin.getRawQuery() != null || origin.getRawFragment() != null
                    || !("https".equals(origin.getScheme()) || (local && "http".equals(origin.getScheme())))) {
                LOGGER.warn("Email change requires a valid public URL");
                throw unavailable();
            }
            return origin.toString().replaceFirst("/+$", "") + "/confirmar-correo#" + token;
        } catch (IllegalArgumentException failure) {
            LOGGER.warn("Email change requires a valid public URL");
            throw unavailable();
        }
    }

    private void send(String recipient, String subject, String text) {
        switch (provider) {
            case "resend" -> resend.send(senderAddress, recipient, subject, text);
            case "smtp" -> sendViaSmtp(recipient, subject, text);
            default -> {
                LOGGER.warn("Email change has an unsupported mail provider");
                throw new MailSendException("Unknown email provider");
            }
        }
    }

    private void sendViaSmtp(String recipient, String subject, String text) {
        JavaMailSender sender = senderProvider.getIfAvailable();
        if (sender == null) {
            LOGGER.warn("Email change is set to use SMTP but no SMTP sender is configured");
            throw new MailSendException("SMTP is not configured");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(senderAddress);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(text);
        sender.send(message);
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudo enviar la confirmacion");
    }
}
