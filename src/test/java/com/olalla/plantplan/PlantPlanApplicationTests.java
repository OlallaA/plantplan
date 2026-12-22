package com.olalla.plantplan;

import com.olalla.plantplan.exception.WeatherProviderException;
import com.olalla.plantplan.weather.WeatherProvider;
import com.olalla.plantplan.weather.WeatherProvider.RainfallDay;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doThrow;
import static org.mockito.ArgumentMatchers.any;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.config.location=classpath:application-test.properties"
)
@ActiveProfiles("test")
class PlantPlanApplicationTests {

    private static final String DATABASE_URL = "jdbc:h2:mem:validation_" + UUID.randomUUID();
    private static final String TEST_PASSWORD = "Validation-12345";

    // Higher precedence than environment variables: never connect to development MySQL.
    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> DATABASE_URL);
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.H2Dialect");
    }

    @DynamicPropertySource
    static void isolatedSigningKey(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        String encodedKey = Base64.getEncoder().encodeToString(key);
        registry.add("plantplan.jwt.secret", () -> encodedKey);
        registry.add("plantplan.email.from", () -> "plantplan@example.test");
        registry.add("plantplan.email.public-url", () -> "https://plantplan.example.test");
    }

    @MockitoBean
    private JavaMailSender mailSender;

    @LocalServerPort
    private int port;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private WeatherProvider weatherProvider;

    @Autowired
    private ObjectMapper json;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Test
    void contextLoads() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertEquals(DATABASE_URL, connection.getMetaData().getURL());
            assertEquals("H2", connection.getMetaData().getDatabaseProductName());
        }
    }

    @Test
    void healthRespondsOverHttp() throws Exception {
        var response = request("GET", "/api/health", null, null);
        assertEquals(200, response.statusCode());
        assertEquals("OK", body(response).path("status").asString());
        assertEquals("plantplan", body(response).path("application").asString());
    }

    @Test
    void protectedEndpointsRejectMissingOrInvalidJwt() throws Exception {
        assertEquals(401, request("GET", "/api/gardens", null, null).statusCode());
        assertEquals(401, request("GET", "/api/gardens", "invalid-token", null).statusCode());
    }

    @Test
    void vitePreflightAllowsAuthorizationHeader() throws Exception {
        var response = preflight("http://localhost:5173");
        assertEquals(200, response.statusCode());
        assertEquals("http://localhost:5173",
                response.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
        assertTrue(response.headers().firstValue("Access-Control-Allow-Methods")
                .orElseThrow().contains("POST"));
        assertTrue(response.headers().firstValue("Access-Control-Allow-Headers")
                .orElseThrow().toLowerCase().contains("authorization"));
    }

    @Test
    void preflightRejectsUnknownOrigin() throws Exception {
        var response = preflight("https://untrusted.example");
        assertEquals(403, response.statusCode());
        assertTrue(response.headers().firstValue("Access-Control-Allow-Origin").isEmpty());
    }

    @Test
    void registrationLoginAndGardenCrudWorkOverHttp() throws Exception {
        var account = registerAndLogin();
        String token = account.path("token").asString();
        assertFalse(token.isBlank());
        assertFalse(account.path("user").has("password"));
        assertEquals("USER", account.path("user").path("role").asString());

        assertEquals(400, request("POST", "/api/gardens", token, Map.of("name", "")).statusCode());
        var created = request("POST", "/api/gardens", token,
                Map.of("name", "Validation garden", "latitude", 42.0, "longitude", -8.0));
        assertEquals(201, created.statusCode());
        long id = body(created).path("id").asLong();
        assertEquals(account.path("user").path("id").asLong(), body(created).path("userId").asLong());

        assertEquals(200, request("GET", "/api/gardens/" + id, token, null).statusCode());
        var listed = request("GET", "/api/gardens", token, null);
        assertEquals(200, listed.statusCode());
        assertEquals(1, body(listed).size());

        var updated = request("PUT", "/api/gardens/" + id, token, Map.of("name", "Updated garden"));
        assertEquals(200, updated.statusCode());
        assertEquals("Updated garden", body(updated).path("name").asString());
        assertEquals(204, request("DELETE", "/api/gardens/" + id, token, null).statusCode());
        assertEquals(404, request("GET", "/api/gardens/" + id, token, null).statusCode());
    }

    @Test
    void changingPasswordRequiresAuthenticationAndTheCurrentPassword() throws Exception {
        var account = registerAndLogin();
        var user = account.path("user");
        String token = account.path("token").asString();
        String email = user.path("email").asString();
        String path = "/api/users/me/password";
        String nextPassword = "Changed-12345678";
        var credentials = Map.of("email", email, "password", TEST_PASSWORD);
        String otherSession = body(request("POST", "/api/auth/login", null, credentials)).path("token").asString();
        assertNotEquals(token, otherSession);
        var change = Map.of("currentPassword", TEST_PASSWORD, "newPassword", nextPassword);

        assertEquals(401, request("PUT", path, null, change).statusCode());
        assertEquals(403, request("PUT", path, token,
                Map.of("currentPassword", "Wrong-1234", "newPassword", nextPassword)).statusCode());
        assertEquals(400, request("PUT", path, token,
                Map.of("currentPassword", TEST_PASSWORD, "newPassword", "á".repeat(37))).statusCode());

        String userPath = "/api/users/" + user.path("id").asLong();
        assertEquals(403, request("PUT", userPath, token,
                Map.of("name", user.path("name").asString(), "email", email, "password", nextPassword)).statusCode());

        assertEquals(204, request("PUT", path, token, change).statusCode());
        assertEquals(401, request("PUT", path, token, change).statusCode());
        assertEquals(401, request("GET", userPath, otherSession, null).statusCode());
        assertEquals(400, request("POST", "/api/auth/login", null,
                Map.of("email", email, "password", TEST_PASSWORD)).statusCode());
        assertEquals(200, request("POST", "/api/auth/login", null,
                Map.of("email", email, "password", nextPassword)).statusCode());
    }

    @Test
    void emailChangeOnlyRequiresAnAuthenticatedSessionAndOneTimeConfirmation() throws Exception {
        var account = registerAndLogin();
        long id = account.path("user").path("id").asLong();
        String oldEmail = account.path("user").path("email").asString();
        String newEmail = UUID.randomUUID() + "@example.test";
        String token = account.path("token").asString();
        String endpoint = "/api/users/me/email-change";
        var payload = Map.of("email", newEmail, "language", "es");

        assertEquals(401, request("PUT", "/api/users/me/name", null, Map.of("name", "Nome novo")).statusCode());
        var name = request("PUT", "/api/users/me/name", token, Map.of("name", "  Nome novo  "));
        assertEquals(200, name.statusCode(), name::body);
        assertEquals("Nome novo", body(name).path("name").asString());
        assertEquals(409, request("PUT", "/api/users/" + id, token,
                Map.of("name", "Nome novo", "email", newEmail, "currentPassword", TEST_PASSWORD)).statusCode());
        assertEquals(401, request("POST", endpoint, null, payload).statusCode());
        verifyNoInteractions(mailSender);
        assertEquals(204, request("POST", endpoint, token, payload).statusCode());
        assertEquals(429, request("POST", endpoint, token, payload).statusCode());

        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(2)).send(messages.capture());
        assertArrayEquals(new String[]{newEmail}, messages.getAllValues().getFirst().getTo());
        assertArrayEquals(new String[]{oldEmail}, messages.getAllValues().getLast().getTo());
        String confirmationToken = messages.getAllValues().getFirst().getText().split("/confirmar-correo#")[1];
        assertTrue(confirmationToken.matches("[A-Za-z0-9_-]{43}"));
        assertEquals(oldEmail, body(request("GET", "/api/users/" + id, token, null)).path("email").asString());
        assertEquals(400, request("POST", "/api/auth/login", null,
                Map.of("email", newEmail, "password", TEST_PASSWORD)).statusCode());

        var confirmed = request("POST", "/api/users/email-change/confirm", null, Map.of("token", confirmationToken));
        assertEquals(200, confirmed.statusCode(), confirmed::body);
        assertEquals(id, body(confirmed).asLong());
        assertEquals(400, request("POST", "/api/users/email-change/confirm", null, Map.of("token", confirmationToken)).statusCode());
        assertEquals(401, request("GET", "/api/users/" + id, token, null).statusCode());
        assertEquals(400, request("POST", "/api/auth/login", null,
                Map.of("email", oldEmail, "password", TEST_PASSWORD)).statusCode());
        var signedIn = request("POST", "/api/auth/login", null, Map.of("email", newEmail, "password", TEST_PASSWORD));
        assertEquals(200, signedIn.statusCode(), signedIn::body);
        assertEquals("Nome novo", body(signedIn).path("user").path("name").asString());
    }

    @Test
    void failedEmailDeliveryRollsBackAndExpiredLinksDoNotChangeTheAccount() throws Exception {
        var account = registerAndLogin();
        long id = account.path("user").path("id").asLong();
        String token = account.path("token").asString();
        var payload = Map.of("email", UUID.randomUUID() + "@example.test");
        doThrow(new MailSendException("SMTP unavailable")).doNothing().when(mailSender).send(any(SimpleMailMessage.class));

        assertEquals(503, request("POST", "/api/users/me/email-change", token, payload).statusCode());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertNull(jdbc.queryForObject("select pending_email from users where id = ?", String.class, id));
        assertEquals(204, request("POST", "/api/users/me/email-change", token, payload).statusCode());
        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(3)).send(messages.capture());
        String confirmation = messages.getAllValues().get(1).getText().split("/confirmar-correo#")[1];
        jdbc.update("update users set email_change_expires_at = ? where id = ?", java.sql.Timestamp.from(Instant.EPOCH), id);
        assertEquals(400, request("POST", "/api/users/email-change/confirm", null, Map.of("token", confirmation)).statusCode());
        assertEquals(account.path("user").path("email").asString(),
                body(request("GET", "/api/users/" + id, token, null)).path("email").asString());
    }

    @Test
    void logoutRevokesOnlyTheCurrentSession() throws Exception {
        var account = registerAndLogin();
        String firstToken = account.path("token").asString();
        String email = account.path("user").path("email").asString();
        var login = Map.of("email", email, "password", TEST_PASSWORD);
        String secondToken = body(request("POST", "/api/auth/login", null, login)).path("token").asString();
        assertEquals(401, request("POST", "/api/auth/logout", null, null).statusCode());
        assertEquals(204, request("POST", "/api/auth/logout", firstToken, null).statusCode());
        assertEquals(401, request("GET", "/api/gardens", firstToken, null).statusCode());
        assertEquals(200, request("GET", "/api/gardens", secondToken, null).statusCode());
    }

    @Test
    void registrationAppliesPasswordPolicyAndRepeatedLoginAttemptsAreLimited() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        for (String password : List.of("Short-1234", "á".repeat(37))) {
            assertEquals(400, request("POST", "/api/auth/register", null,
                    Map.of("name", "Validation user", "email", email, "password", password)).statusCode());
        }
        assertEquals(201, request("POST", "/api/auth/register", null,
                Map.of("name", "Validation user", "email", email, "password", TEST_PASSWORD)).statusCode());
        var incorrect = Map.of("email", email, "password", "Incorrect-password");
        for (int attempt = 0; attempt < 8; attempt++) {
            assertEquals(400, request("POST", "/api/auth/login", null, incorrect).statusCode());
        }
        assertEquals(429, request("POST", "/api/auth/login", null, incorrect).statusCode());
    }

    @Test
    void gardenCoordinatesMustBePairedAndWithinBounds() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String path = "/api/gardens";
        assertEquals(400, request("POST", path, token, Map.of("name", "Missing longitude", "latitude", 42)).statusCode());
        long id = createRecord(token, "gardens", Map.of("name", "Located garden", "latitude", 42, "longitude", -8));
        assertEquals(400, request("PUT", path + "/" + id, token,
                Map.of("name", "Invalid longitude", "latitude", 42, "longitude", 181)).statusCode());
        var saved = body(request("GET", path + "/" + id, token, null));
        assertEquals(-8.0, saved.path("longitude").asDouble());
    }

    @Test
    void usersCannotAccessEachOthersGardensOrListAccounts() throws Exception {
        String ownerToken = registerAndLogin().path("token").asString();
        var created = request("POST", "/api/gardens", ownerToken, Map.of("name", "Private garden"));
        assertEquals(201, created.statusCode());
        String path = "/api/gardens/" + body(created).path("id").asLong();
        String otherToken = registerAndLogin().path("token").asString();

        assertEquals(403, request("GET", path, otherToken, null).statusCode());
        assertEquals(403, request("PUT", path, otherToken, Map.of("name", "Forbidden")).statusCode());
        assertEquals(403, request("DELETE", path, otherToken, null).statusCode());
        assertEquals(403, request("GET", "/api/users", otherToken, null).statusCode());
        assertEquals(0, body(request("GET", "/api/gardens", otherToken, null)).size());
        assertEquals(200, request("GET", path, ownerToken, null).statusCode());
    }

    @Test
    void deletingGardenRemovesItsCropsAndRemindersButKeepsTheSharedInventory() throws Exception {
        JsonNode account = registerAndLogin();
        String token = account.path("token").asString();
        long user = account.path("user").path("id").asLong();
        long garden = createRecord(token, "gardens", Map.of("name", "Garden to delete"));
        var cultivation = linkedCultivation(token, garden);
        long gardenReminder = addReminder(user, "garden_id", garden);
        long cropReminder = addReminder(user, "crop_id", cultivation.crop());
        long seedReminder = addReminder(user, "seed_id", cultivation.seed());
        long siblingGarden = createRecord(token, "gardens", Map.of("name", "Garden to keep"));
        long siblingCrop = createRecord(token, "crops", Map.of(
                "gardenId", siblingGarden, "cropSheetId", cultivation.sheet(), "initialQuantity", 2));
        long siblingReminder = addReminder(user, "crop_id", siblingCrop);

        assertStatus(204, "DELETE", "gardens/" + garden, token);
        assertStatus(404, "GET", "gardens/" + garden, token);
        assertStatus(404, "GET", "crops/" + cultivation.crop(), token);
        assertStatus(404, "GET", "reminders/" + gardenReminder, token);
        assertStatus(404, "GET", "reminders/" + cropReminder, token);
        assertStatus(200, "GET", "crop-sheets/" + cultivation.sheet(), token);
        assertStatus(200, "GET", "seeds/" + cultivation.seed(), token);
        assertStatus(200, "GET", "seedlings/" + cultivation.seedling(), token);
        assertStatus(200, "GET", "crops/" + siblingCrop, token);
        assertStatus(200, "GET", "reminders/" + seedReminder, token);
        assertStatus(200, "GET", "reminders/" + siblingReminder, token);
    }

    @Test
    void deletingCropSheetRemovesItsInventoryAndRemindersButKeepsTheGarden() throws Exception {
        JsonNode account = registerAndLogin();
        String token = account.path("token").asString();
        long user = account.path("user").path("id").asLong();
        long garden = createRecord(token, "gardens", Map.of("name", "Shared garden"));
        var cultivation = linkedCultivation(token, garden);
        var sibling = linkedCultivation(token, garden);
        long gardenReminder = addReminder(user, "garden_id", garden);
        long siblingReminder = addReminder(user, "crop_id", sibling.crop());
        long sheetReminder = addReminder(user, "crop_sheet_id", cultivation.sheet());
        long seedReminder = addReminder(user, "seed_id", cultivation.seed());
        long seedlingReminder = addReminder(user, "seedling_id", cultivation.seedling());
        long cropReminder = addReminder(user, "crop_id", cultivation.crop());

        String otherToken = registerAndLogin().path("token").asString();
        assertStatus(403, "DELETE", "crop-sheets/" + cultivation.sheet(), otherToken);
        assertStatus(200, "GET", "reminders/" + sheetReminder, token);
        assertStatus(204, "DELETE", "crop-sheets/" + cultivation.sheet(), token);
        assertStatus(404, "GET", "crop-sheets/" + cultivation.sheet(), token);
        assertStatus(404, "GET", "seeds/" + cultivation.seed(), token);
        assertStatus(404, "GET", "seedlings/" + cultivation.seedling(), token);
        assertStatus(404, "GET", "crops/" + cultivation.crop(), token);
        for (long reminder : new long[]{sheetReminder, seedReminder, seedlingReminder, cropReminder}) {
            assertStatus(404, "GET", "reminders/" + reminder, token);
        }
        assertStatus(200, "GET", "gardens/" + garden, token);
        assertStatus(200, "GET", "crop-sheets/" + sibling.sheet(), token);
        assertStatus(200, "GET", "crops/" + sibling.crop(), token);
        assertStatus(200, "GET", "reminders/" + gardenReminder, token);
        assertStatus(200, "GET", "reminders/" + siblingReminder, token);
    }

    @Test
    void deletingAccountRemovesOwnedRecordsAndKeepsOtherAccounts() throws Exception {
        JsonNode account = registerAndLogin();
        String token = account.path("token").asString();
        long user = account.path("user").path("id").asLong();
        long garden = createRecord(token, "gardens", Map.of("name", "Owned garden"));
        var cultivation = linkedCultivation(token, garden);
        long linkedReminder = addReminder(user, "crop_id", cultivation.crop());
        long accountReminder = addReminder(user, "user_id", user);

        JsonNode otherAccount = registerAndLogin();
        String otherToken = otherAccount.path("token").asString();
        long otherUser = otherAccount.path("user").path("id").asLong();
        long otherGarden = createRecord(otherToken, "gardens", Map.of("name", "Other account's garden"));
        long otherReminder = addReminder(otherUser, "garden_id", otherGarden);
        var deletion = Map.of("currentPassword", TEST_PASSWORD);
        assertEquals(403, request("DELETE", "/api/users/" + user, otherToken, deletion).statusCode());
        assertStatus(200, "GET", "reminders/" + accountReminder, token);

        assertEquals(400, request("DELETE", "/api/users/" + user, token, null).statusCode());
        assertEquals(403, request("DELETE", "/api/users/" + user, token,
                Map.of("currentPassword", "Wrong-password")).statusCode());
        assertEquals(204, request("DELETE", "/api/users/" + user, token, deletion).statusCode());
        assertStatus(401, "GET", "gardens", token);
        assertStatus(404, "GET", "users/" + user, otherToken);
        assertStatus(404, "GET", "gardens/" + garden, otherToken);
        assertStatus(404, "GET", "crop-sheets/" + cultivation.sheet(), otherToken);
        assertStatus(404, "GET", "seeds/" + cultivation.seed(), otherToken);
        assertStatus(404, "GET", "seedlings/" + cultivation.seedling(), otherToken);
        assertStatus(404, "GET", "crops/" + cultivation.crop(), otherToken);
        assertStatus(404, "GET", "reminders/" + linkedReminder, otherToken);
        assertStatus(404, "GET", "reminders/" + accountReminder, otherToken);
        assertStatus(200, "GET", "gardens/" + otherGarden, otherToken);
        assertStatus(200, "GET", "reminders/" + otherReminder, otherToken);
    }

    @Test
    void sufficientRainDefersGroupedWateringOnceAndChecksAgainTheNextDay() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(true);
        createRecord(fixture.token(), "crops", Map.of(
                "cropSheetId", fixture.sheet(), "gardenId", fixture.garden(),
                "initialQuantity", 2, "transplantDate", today.minusDays(3).toString()));
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72))
                .thenReturn(List.of(new RainfallDay(today, 5.0)));

        var shown = listReminders(fixture, today, today);
        assertEquals(1, shown.size());
        var deferred = wateringFor(shown, fixture.crop());
        assertEquals("DEFERRED_BY_RAIN", deferred.path("wateringWeather").asString());
        assertEquals(today.plusDays(1).toString(), deferred.path("scheduledDate").asString());
        assertEquals(shown, listReminders(fixture, today, today));
        verify(weatherProvider).fetchRecentAndExpectedRainfall(42.24, -8.72);

        long reminderId = deferred.path("id").asLong();
        jdbc.update("update reminders set rain_deferred_on = ?, scheduled_date = ? where id = ?",
                today.minusDays(1), today, reminderId);
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72))
                .thenReturn(List.of(new RainfallDay(today.minusDays(1), 1.0), new RainfallDay(today, 2.0)));
        var reconsidered = wateringFor(listReminders(fixture, today, today), fixture.crop());
        assertEquals(reminderId, reconsidered.path("id").asLong());
        assertEquals(today.toString(), reconsidered.path("scheduledDate").asString());
        assertEquals("RAIN_INSUFFICIENT", reconsidered.path("wateringWeather").asString());
    }

    @Test
    void completingGroupedWateringReschedulesTheWholeCultivationInItsGarden() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(false);
        long sibling = createRecord(fixture.token(), "crops", Map.of(
                "cropSheetId", fixture.sheet(), "gardenId", fixture.garden(),
                "initialQuantity", 1, "transplantDate", today.minusDays(4).toString()));
        long otherGarden = createRecord(fixture.token(), "gardens", Map.of("name", "Other garden"));
        long otherCrop = createRecord(fixture.token(), "crops", Map.of(
                "cropSheetId", fixture.sheet(), "gardenId", otherGarden,
                "initialQuantity", 1, "transplantDate", today.minusDays(3).toString()));
        long legacyDuplicate = addReminder(fixture.user(), "crop_id", sibling);
        jdbc.update("update reminders set crop_sheet_id = ?, garden_id = ? where id = ?",
                fixture.sheet(), fixture.garden(), legacyDuplicate);

        var due = listReminders(fixture, today, today);
        assertEquals(2, due.size());
        long groupReminder = wateringFor(due, fixture.crop()).path("id").asLong();
        long otherReminder = wateringFor(due, otherCrop).path("id").asLong();
        assertStatus(200, "POST", "reminders/" + groupReminder + "/complete", fixture.token());
        assertEquals(otherReminder, wateringFor(listReminders(fixture, today, today), otherCrop).path("id").asLong());

        LocalDate nextDate = today.plusDays(3);
        var upcoming = listReminders(fixture, today.plusDays(1), nextDate);
        assertEquals(1, upcoming.size());
        long nextId = wateringFor(upcoming, fixture.crop()).path("id").asLong();
        assertStatus(400, "POST", "reminders/" + nextId + "/complete", fixture.token());
        assertEquals("PENDING", wateringFor(listReminders(fixture, nextDate, nextDate), fixture.crop()).path("estado").asString());
        assertStatus(204, "DELETE", "crops/" + fixture.crop(), fixture.token());
        var remaining = wateringFor(listReminders(fixture, nextDate, nextDate), sibling);
        assertEquals(nextId, remaining.path("id").asLong());
        assertStatus(200, "GET", "reminders/" + groupReminder, fixture.token());
    }

    @Test
    void insufficientRainLeavesWateringPendingAtItsOriginalDate() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(true);
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72))
                .thenReturn(List.of(new RainfallDay(today.minusDays(1), 0.0), new RainfallDay(today, 4.9)));

        var reminder = wateringFor(listReminders(fixture, today, today), fixture.crop());
        assertEquals("PENDING", reminder.path("estado").asString());
        assertEquals("RAIN_INSUFFICIENT", reminder.path("wateringWeather").asString());
        assertEquals(today.toString(), reminder.path("scheduledDate").asString());
    }

    @Test
    void absentRainfallUnavailableProviderAndMissingCoordinatesKeepWateringPending() throws Exception {
        LocalDate today = reminderToday();
        var withoutLocation = dueWatering(false);
        assertUnverifiedWatering(withoutLocation, today);
        verifyNoInteractions(weatherProvider);

        var withLocation = dueWatering(true);
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72))
                .thenReturn(List.of(new RainfallDay(today, null)))
                .thenThrow(new WeatherProviderException("Weather unavailable"));
        assertUnverifiedWatering(withLocation, today);
        assertUnverifiedWatering(withLocation, today);
    }

    @Test
    void manualWateringOverridesRecentRainAndRestartsTheFrequencyOnlyOnce() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(true);
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72))
                .thenReturn(List.of(new RainfallDay(today.minusDays(1), 8.0), new RainfallDay(today, 0.0)));
        var deferred = wateringFor(listReminders(fixture, today, today), fixture.crop());
        assertEquals("DEFERRED_BY_RAIN", deferred.path("wateringWeather").asString());
        String completePath = "/api/reminders/" + deferred.path("id").asLong() + "/complete";
        String otherToken = registerAndLogin().path("token").asString();
        assertEquals(403, request("POST", completePath, otherToken, null).statusCode());

        var completed = request("POST", completePath, fixture.token(), null);
        assertEquals(200, completed.statusCode(), completed::body);
        assertEquals("COMPLETED", body(completed).path("estado").asString());
        var repeated = request("POST", completePath, fixture.token(), null);
        assertEquals(200, repeated.statusCode(), repeated::body);
        assertEquals(body(completed), body(repeated));

        var upcoming = listReminders(fixture, today.plusDays(2), today.plusDays(7));
        assertEquals(1, upcoming.size());
        var next = wateringFor(upcoming, fixture.crop());
        assertEquals("PENDING", next.path("estado").asString());
        assertEquals(today.plusDays(3).toString(), next.path("scheduledDate").asString());
        verify(weatherProvider).fetchRecentAndExpectedRainfall(42.24, -8.72);
    }

    @Test
    void manualCompletionWinsWhileTheRainForecastIsInFlight() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(true);
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72)).thenReturn(List.of());
        long id = wateringFor(listReminders(fixture, today, today), fixture.crop()).path("id").asLong();
        var readingWeather = new CountDownLatch(1);
        var releaseForecast = new CountDownLatch(1);
        when(weatherProvider.fetchRecentAndExpectedRainfall(42.24, -8.72)).thenAnswer(invocation -> {
            readingWeather.countDown();
            assertTrue(releaseForecast.await(8, TimeUnit.SECONDS));
            return List.of(new RainfallDay(today, 8.0));
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var listing = executor.submit(() -> listReminders(fixture, today, today));
            try {
                assertTrue(readingWeather.await(8, TimeUnit.SECONDS));
                assertStatus(200, "POST", "reminders/" + id + "/complete", fixture.token());
            } finally {
                releaseForecast.countDown();
            }
            var result = wateringFor(listing.get(8, TimeUnit.SECONDS), fixture.crop());
            assertEquals("COMPLETED", result.path("estado").asString());
            assertEquals(today.toString(), result.path("scheduledDate").asString());
            assertEquals(1, listReminders(fixture, today.plusDays(1), today.plusDays(7)).size());
        }
    }

    @Test
    void completedHistoryIsPrivatePaginatedAndSortedByActualCompletion() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(false);
        String history = "users/" + fixture.user() + "/reminders/completed";
        long watering = wateringFor(listReminders(fixture, today, today), fixture.crop()).path("id").asLong();
        long oldest = 0;
        LocalDateTime historyStart = today.minusDays(1).atStartOfDay();
        for (int entry = 0; entry < 20; entry++) {
            long id = addReminder(fixture.user(), "crop_id", fixture.crop());
            if (entry == 0) oldest = id;
            jdbc.update("update reminders set status = 'COMPLETED', completed_at = ? where id = ?",
                    historyStart.plusMinutes(entry), id);
        }
        long pending = addReminder(fixture.user(), "user_id", fixture.user());
        JsonNode otherAccount = registerAndLogin();
        String otherToken = otherAccount.path("token").asString();
        long otherUser = otherAccount.path("user").path("id").asLong();
        long otherReminder = addReminder(otherUser, "user_id", otherUser);
        jdbc.update("update reminders set status = 'COMPLETED', completed_at = ? where id = ?",
                historyStart, otherReminder);
        assertStatus(200, "POST", "reminders/" + watering + "/complete", fixture.token());

        assertStatus(401, "GET", history, null);
        assertStatus(403, "GET", history, otherToken);
        assertStatus(400, "GET", history + "?page=-1", fixture.token());

        var first = body(request("GET", "/api/" + history, fixture.token(), null));
        assertEquals(20, first.path("items").size());
        assertTrue(first.path("hasMore").asBoolean());
        assertEquals(watering, first.path("items").get(0).path("id").asLong());
        assertTrue(first.path("items").get(0).path("completedAt").asString().startsWith(today.toString()));
        for (JsonNode entry : first.path("items")) {
            assertEquals("COMPLETED", entry.path("estado").asString());
            assertNotEquals(pending, entry.path("id").asLong());
            assertNotEquals(otherReminder, entry.path("id").asLong());
        }
        var second = body(request("GET", "/api/" + history + "?page=1", fixture.token(), null));
        assertFalse(second.path("hasMore").asBoolean());
        assertEquals(1, second.path("items").size());
        assertEquals(oldest, second.path("items").get(0).path("id").asLong());
    }

    @Test
    void editingTheSheetUpdatesWateringAndRejectsExcessiveReminderRanges() throws Exception {
        LocalDate today = reminderToday();
        var fixture = dueWatering(false);
        long originalId = wateringFor(listReminders(fixture, today, today), fixture.crop()).path("id").asLong();
        var edited = request("PUT", "/api/crop-sheets/" + fixture.sheet(), fixture.token(),
                Map.of("name", "Watering fixture", "wateringFrequencyDays", 6));
        assertEquals(200, edited.statusCode(), edited::body);
        assertEquals(0, listReminders(fixture, today, today).size());
        var next = wateringFor(listReminders(fixture, today, today.plusDays(7)), fixture.crop());
        assertEquals(originalId, next.path("id").asLong());
        assertEquals(today.plusDays(3).toString(), next.path("scheduledDate").asString());
        assertStatus(400, "GET", "users/" + fixture.user() + "/reminders?from=" + today
                + "&to=" + today.plusDays(366), fixture.token());
    }

    @Test
    void completedSeasonDoesNotRecreateItsWarningButKeepsTheNextSeason() throws Exception {
        LocalDate start = reminderToday().withDayOfMonth(1);
        JsonNode account = registerAndLogin();
        String token = account.path("token").asString();
        var sheet = createRecord(token, "crop-sheets", Map.of("name", "Season fixture",
                "sowingStartMonth", start.getMonth().name(), "sowingEndMonth", start.getMonth().name()));
        var fixture = new WateringFixture(token, account.path("user").path("id").asLong(), 0, sheet, 0);
        createRecord(token, "seeds", Map.of("cropSheetId", sheet, "quantity", 3));
        var reminders = listReminders(fixture, start, start.plusDays(25));
        assertEquals(2, reminders.size());
        long opening = reminders.get(0).path("id").asLong();
        assertStatus(200, "POST", "reminders/" + opening + "/complete", token);
        var reloaded = listReminders(fixture, start, start.plusDays(25));
        assertEquals(1, reloaded.size());
        assertEquals("COMPLETED", reloaded.get(0).path("estado").asString());
        assertEquals(2, listReminders(fixture, start.plusYears(1), start.plusYears(1).plusDays(25)).size());
    }

    private record WateringFixture(String token, long user, long garden, long sheet, long crop) {
    }

    private WateringFixture dueWatering(boolean coordinates) throws Exception {
        JsonNode account = registerAndLogin();
        String token = account.path("token").asString();
        var location = coordinates
                ? Map.<String, Object>of("name", "Watering garden", "latitude", 42.24, "longitude", -8.72)
                : Map.<String, Object>of("name", "Watering garden");
        long garden = createRecord(token, "gardens", location);
        long sheet = createRecord(token, "crop-sheets", Map.of("name", "Watering fixture", "wateringFrequencyDays", 3));
        long crop = createRecord(token, "crops", Map.of("cropSheetId", sheet, "gardenId", garden,
                "initialQuantity", 2, "transplantDate", reminderToday().minusDays(3).toString()));
        return new WateringFixture(token, account.path("user").path("id").asLong(), garden, sheet, crop);
    }

    private LocalDate reminderToday() {
        return LocalDate.now(ZoneId.of("Europe/Madrid"));
    }

    @Test
    void transplantReminderTracksTheSowingWindowAndKeepsOnePendingReminderPerLot() throws Exception {
        var account = registerAndLogin();
        String token = account.path("token").asString();
        long userId = account.path("user").path("id").asLong();
        long sheet = createRecord(token, "crop-sheets", Map.of("name", "Tomate"));
        long lot = createRecord(token, "seedlings", Map.of("cropSheetId", sheet, "sownQuantity", 3));
        LocalDate today = reminderToday();
        String reminders = "/api/users/" + userId + "/reminders";

        assertEquals(0, reminderRange(token, reminders, today, today).size());
        // Simulate a sowing saved before the reminder feature was installed.
        jdbc.update("update seedlings set sowing_date = ? where id = ?", today.minusDays(14), lot);
        assertEquals(0, reminderRange(token, reminders, today, today.plusDays(2)).size());
        jdbc.update("update seedlings set sowing_date = ? where id = ?", today.minusDays(15), lot);
        assertEquals(0, reminderRange(token, reminders, today.minusDays(1), today.minusDays(1)).size());
        var active = reminderRange(token, reminders, today, today);
        assertEquals(1, active.size());
        assertEquals("TRANSPLANT_AFTER_SOWING", active.get(0).path("tipo").asString());
        assertEquals(lot, active.get(0).path("seedlingId").asLong());
        assertEquals(today.toString(), active.get(0).path("scheduledDate").asString());
        assertEquals(today.plusMonths(1).toString(), active.get(0).path("expiresOn").asString());
        long id = active.get(0).path("id").asLong();
        assertEquals(id, reminderRange(token, reminders, today, today).get(0).path("id").asLong());
        assertEquals(1, reminderRange(token, reminders, today.plusMonths(1).minusDays(1),
                today.plusMonths(1).minusDays(1)).size());
        assertEquals(0, reminderRange(token, reminders, today.plusMonths(1), today.plusMonths(1)).size());

        jdbc.update("update seedlings set sowing_date = ? where id = ?", today.minusDays(16), lot);
        var edited = reminderRange(token, reminders, today, today);
        assertEquals(1, edited.size());
        assertEquals(id, edited.get(0).path("id").asLong());
        assertEquals(today.minusDays(1).toString(), edited.get(0).path("scheduledDate").asString());

        jdbc.update("update seedlings set sowing_date = ? where id = ?", today.minusMonths(2), lot);
        assertEquals(0, reminderRange(token, reminders, today, today).size());
    }

    private JsonNode reminderRange(String token, String path, LocalDate from, LocalDate to) throws Exception {
        var response = request("GET", path + "?from=" + from + "&to=" + to, token, null);
        assertEquals(200, response.statusCode(), response::body);
        return body(response);
    }

    private JsonNode listReminders(WateringFixture fixture, LocalDate from, LocalDate to) throws Exception {
        return reminderRange(fixture.token(), "/api/users/" + fixture.user() + "/reminders", from, to);
    }

    private JsonNode wateringFor(JsonNode reminders, long crop) {
        for (JsonNode reminder : reminders) {
            if (reminder.path("cropId").asLong() == crop && reminder.path("tipo").asString().equals("WATERING")) {
                return reminder;
            }
        }
        return fail("Missing watering reminder for crop " + crop);
    }

    private void assertUnverifiedWatering(WateringFixture fixture, LocalDate today) throws Exception {
        var reminder = wateringFor(listReminders(fixture, today, today), fixture.crop());
        assertEquals("PENDING", reminder.path("estado").asString());
        assertEquals("UNVERIFIED", reminder.path("wateringWeather").asString());
        assertEquals(today.toString(), reminder.path("scheduledDate").asString());
    }

    private record LinkedCultivation(long sheet, long seed, long seedling, long crop) {
    }

    private LinkedCultivation linkedCultivation(String token, long garden) throws Exception {
        long sheet = createRecord(token, "crop-sheets", Map.of("name", "Sheet " + UUID.randomUUID()));
        long seed = createRecord(token, "seeds", Map.of("cropSheetId", sheet, "quantity", 5));
        long seedling = createRecord(token, "seedlings", Map.of("cropSheetId", sheet, "sownQuantity", 3));
        long crop = createRecord(token, "crops", Map.of(
                "cropSheetId", sheet, "gardenId", garden, "initialQuantity", 2));
        return new LinkedCultivation(sheet, seed, seedling, crop);
    }

    private long createRecord(String token, String path, Map<String, Object> payload) throws Exception {
        var response = request("POST", "/api/" + path, token, payload);
        assertEquals(201, response.statusCode(), response::body);
        return body(response).path("id").asLong();
    }

    private long addReminder(long user, String link, long target) {
        String title = "Deletion fixture " + UUID.randomUUID();
        // Historical reminders may have only a child reference or belong only to their owner.
        jdbc.update("""
                insert into reminders (user_id, garden_id, crop_sheet_id, seed_id, seedling_id, crop_id,
                                       type, status, scheduled_date, title)
                values (?, ?, ?, ?, ?, ?, 'WATERING', 'PENDING', ?, ?)
                """, user, link.equals("garden_id") ? target : null, link.equals("crop_sheet_id") ? target : null,
                link.equals("seed_id") ? target : null, link.equals("seedling_id") ? target : null,
                link.equals("crop_id") ? target : null, LocalDate.now(), title);
        return jdbc.queryForObject("select id from reminders where title = ?", Long.class, title);
    }

    private void assertStatus(int status, String method, String path, String token) throws Exception {
        var response = request(method, "/api/" + path, token, null);
        assertEquals(status, response.statusCode(), response::body);
    }

    @Test
    void stockReusesTheSameSheetAndRejectsDuplicateRenames() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        var first = request("POST", "/api/seeds/stock", token, Map.of(
                "name", "Tomate", "variety", "Cherry", "quantity", 30, "notes", "Primeiro sobre"));
        assertEquals(200, first.statusCode());
        long sheetId = body(first).path("cropSheet").path("id").asLong();
        long seedId = body(first).path("seed").path("id").asLong();
        var added = request("POST", "/api/seeds/stock", token, Map.of(
                "name", " tomate ", "variety", " cherry ", "quantity", 12, "notes", "Segundo sobre"));
        assertEquals(200, added.statusCode());
        assertEquals(sheetId, body(added).path("cropSheet").path("id").asLong());
        var seed = body(added).path("seed");
        assertEquals(seedId, seed.path("id").asLong());
        assertEquals(42, seed.path("quantity").asInt());
        assertEquals("Primeiro sobre\nSegundo sobre", seed.path("notes").asString());

        var otherVariety = request("POST", "/api/seeds/stock", token,
                Map.of("name", "Tomate", "variety", "Rosa", "quantity", 5));
        assertEquals(200, otherVariety.statusCode());
        long secondSheetId = body(otherVariety).path("cropSheet").path("id").asLong();
        assertNotEquals(sheetId, secondSheetId);
        assertEquals(409, request("PUT", "/api/crop-sheets/" + secondSheetId, token,
                Map.of("name", " TOMATE ", "variety", "Cherry")).statusCode());
        assertEquals(409, request("POST", "/api/crop-sheets", token,
                Map.of("name", "Tomate", "variety", "Cherry")).statusCode());
        assertEquals(403, request("PUT", "/api/crop-sheets/" + sheetId, otherToken,
                Map.of("name", "Tomate", "variety", "Cherry")).statusCode());
        var edited = request("PUT", "/api/crop-sheets/" + sheetId, token, Map.of(
                "name", "Tomate", "variety", "Cherry", "sowingStartMonth", "MARCH", "wateringFrequencyDays", 3));
        assertEquals(200, edited.statusCode());
        assertEquals(3, body(edited).path("sowingStartMonth").asInt());
        assertEquals(2, body(request("GET", "/api/seeds", token, null)).size());
        assertEquals(0, body(request("GET", "/api/seeds", otherToken, null)).size());
    }

    @Test
    void entriesWithoutVarietyReuseTheOnlySheetAndRequireAChoiceWhenAmbiguous() throws Exception {
        String token = registerAndLogin().path("token").asString();
        long garden = createRecord(token, "gardens", Map.of("name", "Garden"));
        long cherry = createRecord(token, "crop-sheets", Map.of(
                "name", "Tomate", "variety", "Cherry", "notes", "Ficha anotada", "wateringFrequencyDays", 3));

        for (String endpoint : List.of("seeds/stock", "seedlings/entry", "crops/entry")) {
            Map<String, Object> input = new HashMap<>(Map.of("name", " tomate ", "quantity", 2));
            if (endpoint.equals("crops/entry")) input.put("gardenId", garden);
            var response = request("POST", "/api/" + endpoint, token, input);
            assertEquals(endpoint.equals("seeds/stock") ? 200 : 201, response.statusCode(), response::body);
            JsonNode sheet = body(response).path("cropSheet");
            assertEquals(cherry, sheet.path("id").asLong());
            assertEquals("Cherry", sheet.path("variety").asString());
            assertEquals("Ficha anotada", sheet.path("notes").asString());
            assertEquals(3, sheet.path("wateringFrequencyDays").asInt());
        }

        var catalogEntry = request("POST", "/api/seeds/stock", token,
                Map.of("name", "Tomate", "catalogId", "tomato", "catalogLanguage", "gl", "quantity", 1));
        assertEquals(200, catalogEntry.statusCode(), catalogEntry::body);
        assertEquals(cherry, body(catalogEntry).path("cropSheet").path("id").asLong());

        long rosa = createRecord(token, "crop-sheets", Map.of("name", "Tomate", "variety", "Rosa"));
        assertEquals(409, request("POST", "/api/seedlings/entry", token,
                Map.of("name", "Tomate", "quantity", 1)).statusCode());
        var chosenVariety = request("POST", "/api/seedlings/entry", token,
                Map.of("name", "Tomate", "variety", "rosa", "quantity", 1));
        assertEquals(201, chosenVariety.statusCode());
        assertEquals(rosa, body(chosenVariety).path("cropSheet").path("id").asLong());
        assertEquals(2, body(request("GET", "/api/crop-sheets", token, null)).size());
    }

    @Test
    void selectedCropSheetKeepsItsDataAndTypedCatalogNameLoadsDefaults() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        long sheet = createRecord(token, "crop-sheets",
                Map.of("name", "Tomate", "variety", "Cherry", "notes", "Notas da miña ficha"));
        long otherSheet = createRecord(token, "crop-sheets", Map.of("name", "Tomate", "variety", "Rosa"));
        var selected = request("POST", "/api/seeds/stock", token, Map.of(
                "cropSheetId", sheet, "name", "Tomate", "quantity", 2, "catalogLanguage", "gl"));
        assertEquals(200, selected.statusCode(), selected::body);
        assertEquals(sheet, body(selected).path("cropSheet").path("id").asLong());
        assertEquals("Notas da miña ficha", body(selected).path("cropSheet").path("notes").asString());
        var plantlet = request("POST", "/api/seedlings/entry", token,
                Map.of("cropSheetId", otherSheet, "name", "Tomate", "quantity", 2));
        assertEquals(201, plantlet.statusCode(), plantlet::body);
        assertEquals(otherSheet, body(plantlet).path("seedling").path("cropSheetId").asLong());
        assertEquals(403, request("POST", "/api/seeds/stock", otherToken,
                Map.of("cropSheetId", sheet, "name", "Tomate", "quantity", 2)).statusCode());
        assertEquals(2, body(request("GET", "/api/crop-sheets", token, null)).size());

        var catalog = request("POST", "/api/seeds/stock", otherToken,
                Map.of("name", "tomate", "quantity", 2, "catalogLanguage", "es"));
        assertEquals(200, catalog.statusCode(), catalog::body);
        JsonNode catalogSheet = body(catalog).path("cropSheet");
        assertEquals("Tomate", catalogSheet.path("name").asString());
        assertEquals("tomato", catalogSheet.path("catalogIconId").asString());
        assertTrue(catalogSheet.path("sowingStartMonth").asInt() > 0);
        assertTrue(catalogSheet.path("waterMin").asInt() > 0);
    }

    @Test
    void addingStockFromAnExistingSheetCreatesAndIncreasesItsStock() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        var sheet = request("POST", "/api/crop-sheets", token, Map.of("name", "Ajo"));
        assertEquals(201, sheet.statusCode());
        long sheetId = body(sheet).path("id").asLong();
        String seedsPath = "/api/crop-sheets/" + sheetId + "/seeds";
        String stockPath = seedsPath + "/stock";

        var first = request("POST", stockPath, token, Map.of("quantity", 20));
        assertEquals(200, first.statusCode());
        assertEquals(20, body(first).path("quantity").asInt());
        assertEquals(400, request("POST", stockPath, token, Map.of("quantity", 0)).statusCode());
        assertEquals(403, request("POST", stockPath, otherToken, Map.of("quantity", 2)).statusCode());

        var added = request("POST", stockPath, token, Map.of("quantity", 2));
        assertEquals(200, added.statusCode());
        assertEquals(body(first).path("id").asLong(), body(added).path("id").asLong());
        assertEquals(sheetId, body(added).path("cropSheetId").asLong());
        var seeds = body(request("GET", seedsPath, token, null));
        assertEquals(1, seeds.size());
        assertEquals(22, seeds.get(0).path("quantity").asInt());
        assertEquals(1, body(request("GET", "/api/crop-sheets", token, null)).size());
    }

    @Test
    void simultaneousFirstStockAdditionsShareOneSheet() throws Exception {
        String token = registerAndLogin().path("token").asString();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> request("POST", "/api/seeds/stock", token,
                    Map.of("name", "Leituga", "quantity", 7)));
            var second = executor.submit(() -> request("POST", "/api/seeds/stock", token,
                    Map.of("name", "Leituga", "variety", "   ", "quantity", 11)));
            assertEquals(200, first.get().statusCode());
            assertEquals(200, second.get().statusCode());
        }
        var seeds = body(request("GET", "/api/seeds", token, null));
        assertEquals(1, seeds.size());
        assertEquals(18, seeds.get(0).path("quantity").asInt());
        assertEquals(1, body(request("GET", "/api/crop-sheets", token, null)).size());
    }

    @Test
    void sowingAndTransplantingMoveQuantitiesWhileDirectEntriesStayIndependent() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        var stock = request("POST", "/api/seeds/stock", token, Map.of("name", "Leituga", "quantity", 10));
        assertEquals(200, stock.statusCode());
        long sheetId = body(stock).path("cropSheet").path("id").asLong();
        var legacy = request("POST", "/api/seeds", token, Map.of("cropSheetId", sheetId, "quantity", 5));
        assertEquals(201, legacy.statusCode());

        long gardenId = body(request("POST", "/api/gardens", token, Map.of("name", "Own garden"))).path("id").asLong();
        long otherGardenId = body(request("POST", "/api/gardens", otherToken, Map.of("name", "Other garden"))).path("id").asLong();
        var purchased = request("POST", "/api/seedlings", token, Map.of("cropSheetId", sheetId, "sownQuantity", 2));
        assertEquals(201, purchased.statusCode());
        assertTrue(body(purchased).path("sowingDate").isNull());
        long purchasedId = body(purchased).path("id").asLong();
        assertEquals(201, request("POST", "/api/crops", token,
                Map.of("cropSheetId", sheetId, "gardenId", gardenId, "initialQuantity", 5)).statusCode());
        assertEquals(10, body(request("GET", "/api/seeds/" + body(stock).path("seed").path("id").asLong(), token, null))
                .path("quantity").asInt());

        String sow = "/api/crop-sheets/" + sheetId + "/sow";
        assertEquals(403, request("POST", sow, otherToken, Map.of("quantity", 1)).statusCode());
        var sown = request("POST", sow, token, Map.of("quantity", 12));
        assertEquals(201, sown.statusCode());
        var result = body(sown);
        assertEquals(12, result.path("seedling").path("sownQuantity").asInt());
        assertEquals(0, result.path("seeds").get(0).path("quantity").asInt());
        assertEquals(3, result.path("seeds").get(1).path("quantity").asInt());
        assertEquals(409, request("POST", sow, token, Map.of("quantity", 4)).statusCode());
        assertEquals(3, body(request("GET", "/api/seeds/" + body(legacy).path("id").asLong(), token, null))
                .path("quantity").asInt());
        assertEquals(2, body(request("GET", "/api/seedlings", token, null)).size());

        String transplant = "/api/seedlings/" + purchasedId + "/transplant";
        assertEquals(403, request("POST", transplant, token, Map.of("quantity", 1, "gardenId", otherGardenId)).statusCode());
        assertTrue(body(request("GET", "/api/seedlings/" + purchasedId, token, null)).path("transplantedQuantity").isNull());
        var moved = request("POST", transplant, token, Map.of("quantity", 1, "gardenId", gardenId));
        assertEquals(201, moved.statusCode());
        assertEquals(1, body(moved).path("seedling").path("transplantedQuantity").asInt());
        assertEquals(1, body(moved).path("crop").path("initialQuantity").asInt());
        assertEquals(gardenId, body(moved).path("crop").path("gardenId").asLong());
        assertEquals(409, request("POST", transplant, token, Map.of("quantity", 2, "gardenId", gardenId)).statusCode());
        assertEquals(2, body(request("GET", "/api/crops", token, null)).size());
        assertEquals(201, request("POST", transplant, token, Map.of("quantity", 1, "gardenId", gardenId)).statusCode());
        assertEquals(2, body(request("GET", "/api/seedlings/" + purchasedId, token, null)).path("transplantedQuantity").asInt());
    }

    @Test
    void dailyPlantingCombinesMatchingEntriesAndKeepsPriorDatesAndLosses() throws Exception {
        String token = registerAndLogin().path("token").asString();
        long sheet = createRecord(token, "crop-sheets", Map.of("name", "Pemento"));
        long garden = createRecord(token, "gardens", Map.of("name", "Horta"));
        long otherGarden = createRecord(token, "gardens", Map.of("name", "Outra horta"));
        var today = LocalDate.now(java.time.ZoneId.of("Europe/Madrid"));
        long previous = createRecord(token, "crops", Map.of("cropSheetId", sheet, "gardenId", garden,
                "initialQuantity", 5, "transplantDate", today.minusDays(1)));
        var directPlanting = Map.of("name", "Pemento", "cropSheetId", sheet, "gardenId", garden, "quantity", 2);
        var planting = body(request("POST", "/api/crops/entry", token, directPlanting)).path("crop");
        long crop = planting.path("id").asLong();
        assertTrue(crop > 0 && crop != previous);
        assertEquals(today.toString(), planting.path("transplantDate").asString());
        assertEquals(crop, body(request("POST", "/api/crops/entry", token, directPlanting)).path("crop").path("id").asLong());
        assertEquals(200, request("PUT", "/api/crops/" + crop + "/quantity", token,
                Map.of("expectedQuantity", 4, "quantity", 3)).statusCode());
        assertTrue(crop != body(request("POST", "/api/crops/entry", token,
                Map.of("name", "Pemento", "cropSheetId", sheet, "gardenId", otherGarden, "quantity", 1)))
                .path("crop").path("id").asLong());

        var directPlantlets = Map.of("name", "Pemento", "cropSheetId", sheet, "quantity", 2);
        var firstLot = body(request("POST", "/api/seedlings/entry", token, directPlantlets)).path("seedling");
        long lotId = firstLot.path("id").asLong();
        assertTrue(lotId > 0);
        assertTrue(firstLot.path("sowingDate").isNull());
        assertEquals(today.toString(), firstLot.path("registrationDate").asString());
        var transplant = body(request("POST", "/api/seedlings/" + lotId + "/transplant", token,
                Map.of("gardenId", garden, "quantity", 1)));
        assertEquals(crop, transplant.path("crop").path("id").asLong());
        assertEquals(4, transplant.path("crop").path("currentQuantity").asInt());
        var secondLot = body(request("POST", "/api/seedlings/entry", token, directPlantlets)).path("seedling");
        assertEquals(lotId, secondLot.path("id").asLong());
        assertEquals(3, secondLot.path("remainingQuantity").asInt());

        String stockEndpoint = "/api/crop-sheets/" + sheet + "/seeds/quantity";
        var added = request("PUT", stockEndpoint, token, Map.of("expectedQuantity", 0, "quantity", 8));
        assertEquals(200, added.statusCode(), added::body);
        assertEquals(8, body(added).get(0).path("quantity").asInt());
        createRecord(token, "seeds", Map.of("cropSheetId", sheet, "quantity", 5, "notes", "Reserva"));
        assertEquals(409, request("PUT", stockEndpoint, token, Map.of("expectedQuantity", 8, "quantity", 4)).statusCode());
        var reduced = body(request("PUT", stockEndpoint, token, Map.of("expectedQuantity", 13, "quantity", 5)));
        assertEquals(2, reduced.size());
        assertEquals(5, reduced.get(0).path("quantity").asInt() + reduced.get(1).path("quantity").asInt());
        String sow = "/api/crop-sheets/" + sheet + "/sow";
        var sown = body(request("POST", sow, token, Map.of("quantity", 2))).path("seedling");
        assertTrue(sown.path("id").asLong() > 0 && sown.path("id").asLong() != lotId);
        assertEquals(today.toString(), sown.path("sowingDate").asString());
        var moreSown = body(request("POST", sow, token, Map.of("quantity", 1))).path("seedling");
        assertEquals(sown.path("id").asLong(), moreSown.path("id").asLong());
        assertEquals(3, moreSown.path("remainingQuantity").asInt());
        assertEquals(2, body(request("GET", "/api/crop-sheets/" + sheet + "/seedlings", token, null)).size());
    }

    @Test
    void adjustingCultivationQuantitiesKeepsRecordsAndPlantingHistory() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        var stock = body(request("POST", "/api/seeds/stock", token,
                Map.of("catalogId", "lettuce", "name", "Leituga", "quantity", 50)));
        long sheetId = stock.path("cropSheet").path("id").asLong();
        long seedId = stock.path("seed").path("id").asLong();
        long gardenId = body(request("POST", "/api/gardens", token,
                Map.of("name", "Garden"))).path("id").asLong();
        long seedlingId = body(request("POST", "/api/crop-sheets/" + sheetId + "/sow", token,
                Map.of("quantity", 10))).path("seedling").path("id").asLong();
        long cropId = body(request("POST", "/api/seedlings/" + seedlingId + "/transplant", token,
                Map.of("quantity", 5, "gardenId", gardenId))).path("crop").path("id").asLong();
        String seed = "/api/seeds/" + seedId;
        String seedling = "/api/seedlings/" + seedlingId;
        String crop = "/api/crops/" + cropId;

        var seedAdjustment = Map.of("expectedQuantity", 40, "quantity", 30);
        assertEquals(403, request("PUT", seed + "/quantity", otherToken, seedAdjustment).statusCode());
        assertEquals(30, body(request("PUT", seed + "/quantity", token, seedAdjustment)).path("quantity").asInt());
        assertEquals(409, request("PUT", seed + "/quantity", token, seedAdjustment).statusCode());
        assertEquals(400, request("PUT", seed + "/quantity", token,
                Map.of("expectedQuantity", 30, "quantity", 31)).statusCode());
        assertEquals(400, request("PUT", seed + "/quantity", token,
                Map.of("expectedQuantity", 30, "quantity", -1)).statusCode());

        var seedlingAdjustment = Map.of("expectedQuantity", 5, "quantity", 3);
        assertEquals(403, request("PUT", seedling + "/quantity", otherToken, seedlingAdjustment).statusCode());
        assertEquals(3, body(request("PUT", seedling + "/quantity", token, seedlingAdjustment))
                .path("remainingQuantity").asInt());
        assertEquals(409, request("POST", seedling + "/transplant", token,
                Map.of("quantity", 4, "gardenId", gardenId)).statusCode());
        var moved = body(request("POST", seedling + "/transplant", token,
                Map.of("quantity", 1, "gardenId", gardenId))).path("seedling");
        assertEquals(2, moved.path("remainingQuantity").asInt());
        assertEquals(6, moved.path("transplantedQuantity").asInt());

        var cropAdjustment = Map.of("expectedQuantity", 6, "quantity", 4);
        assertEquals(403, request("PUT", crop + "/quantity", otherToken, cropAdjustment).statusCode());
        assertEquals(4, body(request("PUT", crop + "/quantity", token, cropAdjustment))
                .path("currentQuantity").asInt());

        assertEquals(200, request("PUT", seed + "/quantity", token,
                Map.of("expectedQuantity", 30, "quantity", 0)).statusCode());
        assertEquals(200, request("PUT", seedling + "/quantity", token,
                Map.of("expectedQuantity", 2, "quantity", 0)).statusCode());
        assertEquals(200, request("PUT", crop + "/quantity", token,
                Map.of("expectedQuantity", 4, "quantity", 0)).statusCode());
        assertEquals(400, request("PUT", seedling, token,
                Map.of("sownQuantity", 9, "cropSheetId", sheetId)).statusCode());
        assertEquals(400, request("PUT", seedling, token,
                Map.of("sownQuantity", 10, "transplantedQuantity", 5, "cropSheetId", sheetId)).statusCode());
        assertEquals(400, request("PUT", crop, token,
                Map.of("initialQuantity", 4, "gardenId", gardenId, "cropSheetId", sheetId)).statusCode());
        assertEquals(0, body(request("GET", seed, token, null)).path("quantity").asInt());
        var savedLot = body(request("GET", seedling, token, null));
        assertEquals(0, savedLot.path("remainingQuantity").asInt());
        assertEquals(10, savedLot.path("sownQuantity").asInt());
        assertEquals(6, savedLot.path("transplantedQuantity").asInt());
        var savedCrop = body(request("GET", crop, token, null));
        assertEquals(0, savedCrop.path("currentQuantity").asInt());
        assertEquals(6, savedCrop.path("initialQuantity").asInt());
        assertEquals(1, body(request("GET", "/api/crops", token, null)).size());
        assertEquals(200, request("GET", "/api/crop-sheets/" + sheetId, token, null).statusCode());
        assertEquals(200, request("GET", "/api/gardens/" + gardenId, token, null).statusCode());
    }

    @Test
    void directEntriesByNameReuseTheSheetAndRejectForeignGardensWithoutCreatingOne() throws Exception {
        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        long garden = body(request("POST", "/api/gardens", token, Map.of("name", "Own garden"))).path("id").asLong();
        long foreign = body(request("POST", "/api/gardens", otherToken, Map.of("name", "Other garden"))).path("id").asLong();

        var plantlets = request("POST", "/api/seedlings/entry", token,
                Map.of("name", "Leituga", "variety", "Marabilla", "quantity", 2));
        assertEquals(201, plantlets.statusCode());
        long sheet = body(plantlets).path("cropSheet").path("id").asLong();
        assertEquals("lettuce", body(plantlets).path("cropSheet").path("catalogIconId").asString());
        assertTrue(body(plantlets).path("cropSheet").path("waterMin").isNull());
        assertEquals(sheet, body(plantlets).path("seedling").path("cropSheetId").asLong());
        assertEquals(2, body(plantlets).path("seedling").path("sownQuantity").asInt());
        assertTrue(body(plantlets).path("seedling").path("sowingDate").isNull());

        var crop = request("POST", "/api/crops/entry", token,
                Map.of("name", " leituga ", "variety", "marabilla", "quantity", 5, "gardenId", garden));
        assertEquals(201, crop.statusCode());
        assertEquals(sheet, body(crop).path("crop").path("cropSheetId").asLong());
        assertEquals(5, body(crop).path("crop").path("initialQuantity").asInt());
        assertEquals(403, request("POST", "/api/crops/entry", token,
                Map.of("name", "Uncreated crop", "quantity", 1, "gardenId", foreign)).statusCode());
        assertEquals(1, body(request("GET", "/api/crop-sheets", token, null)).size());
        assertEquals(1, body(request("GET", "/api/crops", token, null)).size());
        assertEquals(0, body(request("GET", "/api/seeds", token, null)).size());
        assertEquals(0, body(request("GET", "/api/crop-sheets", otherToken, null)).size());
    }

    @Test
    void catalogEntriesReuseThePersonalSheetAcrossDestinationsAndLanguages() throws Exception {
        var catalog = request("GET", "/api/catalog", null, null);
        assertEquals(200, catalog.statusCode());
        assertEquals(20, body(catalog).size());
        for (JsonNode crop : body(catalog)) {
            assertTrue(crop.path("waterMin").asInt() > 0);
            assertTrue(crop.path("waterMax").asInt() >= crop.path("waterMin").asInt());
            assertTrue(crop.path("sowingStart").asInt() >= 1 && crop.path("sowingStart").asInt() <= 12);
            assertTrue(crop.path("plantingMethod").isString());
        }

        String token = registerAndLogin().path("token").asString();
        String otherToken = registerAndLogin().path("token").asString();
        long garden = body(request("POST", "/api/gardens", token, Map.of("name", "Catalog garden"))).path("id").asLong();
        var stock = request("POST", "/api/seeds/stock", token,
                Map.of("catalogId", "lettuce", "catalogLanguage", "gl", "name", "Leituga", "quantity", 12));
        assertEquals(200, stock.statusCode());
        JsonNode sheet = body(stock).path("cropSheet");
        long sheetId = sheet.path("id").asLong();
        assertEquals(2, sheet.path("sowingStartMonth").asInt());
        assertEquals("lettuce", sheet.path("catalogIconId").asString());
        assertEquals(3, sheet.path("transplantStartMonth").asInt());
        assertEquals(6, sheet.path("harvestEndMonth").asInt());
        assertEquals(25, sheet.path("waterMin").asInt());
        assertEquals(51, sheet.path("waterMax").asInt());
        assertTrue(sheet.path("notes").asString().contains("colleita"));
        assertTrue(sheet.path("wateringFrequencyDays").isNull());

        var seedlings = request("POST", "/api/seedlings/entry", token,
                Map.of("catalogId", "lettuce", "name", "Lechuga", "quantity", 3));
        assertEquals(201, seedlings.statusCode());
        assertEquals(sheetId, body(seedlings).path("seedling").path("cropSheetId").asLong());

        var planting = request("POST", "/api/crops/entry", token,
                Map.of("catalogId", "lettuce", "name", "Lechuga", "quantity", 2, "gardenId", garden));
        assertEquals(201, planting.statusCode());
        assertEquals(sheetId, body(planting).path("crop").path("cropSheetId").asLong());
        assertEquals(1, body(request("GET", "/api/crop-sheets", token, null)).size());
        assertEquals(12, body(request("GET", "/api/seeds", token, null)).get(0).path("quantity").asInt());
        assertEquals(51, body(request("GET", "/api/crop-sheets/" + sheetId, token, null)).path("waterMax").asInt());
        assertEquals(403, request("GET", "/api/crop-sheets/" + sheetId, otherToken, null).statusCode());
    }

    @Test
    void gardenSheetsWithLegacyCropNamesReturnTheirCatalogIcons() throws Exception {
        String token = registerAndLogin().path("token").asString();
        long garden = body(request("POST", "/api/gardens", token, Map.of("name", "Legacy garden"))).path("id").asLong();
        for (var crop : Map.of("Tomate cherry", "tomato", "Patacas", "potato").entrySet()) {
            var planting = request("POST", "/api/crops/entry", token,
                    Map.of("name", crop.getKey(), "gardenId", garden, "quantity", 2));
            assertEquals(201, planting.statusCode());
            assertEquals(crop.getValue(), body(planting).path("cropSheet").path("catalogIconId").asString());
        }
        var sheets = body(request("GET", "/api/crop-sheets", token, null));
        assertEquals(2, sheets.size());
        for (JsonNode sheet : sheets) {
            assertEquals(sheet.path("name").asString().equals("Patacas") ? "potato" : "tomato",
                    sheet.path("catalogIconId").asString());
        }
    }

    private JsonNode registerAndLogin() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        var registered = request("POST", "/api/auth/register", null,
                Map.of("name", "Validation user", "email", email, "password", TEST_PASSWORD));
        assertEquals(201, registered.statusCode());
        assertFalse(body(registered).has("password"));
        var login = request("POST", "/api/auth/login", null,
                Map.of("email", email, "password", TEST_PASSWORD));
        assertEquals(200, login.statusCode());
        return body(login);
    }

    private HttpResponse<String> preflight(String origin) throws Exception {
        return client.send(HttpRequest.newBuilder(uri("/api/gardens"))
                        .timeout(Duration.ofSeconds(10))
                        .header("Origin", origin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization,Content-Type")
                        .method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> request(String method, String path, String token, Object payload) throws Exception {
        var builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(10));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        var publisher = HttpRequest.BodyPublishers.noBody();
        if (payload != null) {
            builder.header("Content-Type", "application/json");
            publisher = HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload));
        }
        return client.send(builder.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private JsonNode body(HttpResponse<String> response) {
        return json.readTree(response.body());
    }

}
