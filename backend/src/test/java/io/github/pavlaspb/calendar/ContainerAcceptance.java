package io.github.pavlaspb.calendar;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ContainerAcceptance {
	private String container;
	private String site;
	private RestTestClient client;

	@AfterEach
	void stop() throws Exception {
		if (container != null) {
			docker("stop", container);
		}
	}

	private void waitForCalendar(String port) throws Exception {
		site = "http://" + docker("port", container, port + "/tcp");
		client = RestTestClient.bindToServer().baseUrl(site).build();
		await().atMost(Duration.ofSeconds(60)).ignoreExceptions().untilAsserted(() ->
				client.get().uri("/actuator/health").exchange().expectStatus().isOk()
						.expectBody().jsonPath("$.status").isEqualTo("UP"));
	}

	private String docker(String... args) throws IOException, InterruptedException {
		var process = new ProcessBuilder("docker").redirectError(ProcessBuilder.Redirect.INHERIT);
		process.command().addAll(List.of(args));
		var running = process.start();
		if (!running.waitFor(60, TimeUnit.SECONDS)) {
			running.destroyForcibly();
			throw new IOException("Docker timeout: " + args[0]);
		}
		assertEquals(0, running.exitValue(), args[0]);
		return new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
	}

	@Test
	void twoGuestsResolveAnOverlapOnConfiguredPort() throws Exception {
		container = docker("run", "--rm", "-d", "-e", "PORT=10000", "-p", "127.0.0.1::10000",
				System.getProperty("calendar.image"));
		waitForCalendar("10000");
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var a = guest(browser);
			var b = guest(browser);
			assertEquals(200, a.navigate(site + "/book").status());
			assertThat(a.getByText("Пока нет доступных типов встреч")).isVisible();

			var owner = openEmptyCalendar(browser);
			var intro = createType(owner, "Знакомство", 30);
			var review = createType(owner, "Разбор", 60);
			assertEquals(200, a.navigate(site).status());
			a.getByText("Записаться на звонок").click();
			assertThat(a).hasURL(site + "/book");
			a.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions()
					.setHasText("Знакомство")).getByText("Выбрать время").click();
			assertThat(a).hasURL(site + "/book/" + intro);
			owner.context().grantPermissions(List.of("clipboard-read", "clipboard-write"));
			owner.getByRole(AriaRole.LISTITEM).filter(new Locator.FilterOptions().setHasText("Разбор"))
					.getByText("Скопировать ссылку").click();
			assertThat(owner.getByText("Ссылка скопирована")).isVisible();
			var link = (String) owner.evaluate("navigator.clipboard.readText()");
			assertEquals(site + "/book/" + review, link);
			assertEquals(200, b.navigate(link).status());
			new BookingJourney(site, client, owner, availableDay(review)).resolveConflict(a, b);
		}
	}

	@Test
	void replayOnlyRestoresTheOriginalConfirmationUntilRestart() throws Exception {
		container = docker("run", "--rm", "-d", "-p", "127.0.0.1::8080", System.getProperty("calendar.image"));
		waitForCalendar("8080");
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var owner = openEmptyCalendar(browser);
			var type = createType(owner, "Знакомство", 30);
			var journey = new BookingJourney(site, client, owner, availableDay(type));
			var guest = guest(browser);
			guest.navigate(site + "/book/" + type);
			journey.fill(guest, "10:00–10:30", "Лиса", "fox@example.org");
			var confirmation = journey.confirm(guest, "10:00", "10:30");
			var key = confirmation.request().headerValue("Idempotency-Key");
			var body = confirmation.request().postData();
			var json = JsonMapper.shared();
			var repeated = replay(key, body, 201);
			assertArrayEquals(confirmation.body(), repeated);
			assertEquals(json.readTree(confirmation.body()).get("id"), json.readTree(repeated).get("id"));
			journey.assertSchedule(confirmation);

			var changed = ((ObjectNode) json.readTree(body)).put("guestName", "Волк");
			assertEquals("IDEMPOTENCY_KEY_REUSED", json.readTree(replay(key, changed.toString(), 409)).get("code").asString());
			journey.assertSchedule(confirmation);
			owner.getByText("Подробнее").click();
			assertThat(owner.getByText("fox@example.org")).isVisible();
			assertThat(owner.getByText("Обсудим проект")).isVisible();

			docker("restart", container);
			waitForCalendar("8080");
			openEmptyCalendar(browser);
			client.get().uri("/api/meeting-types/" + type).exchange().expectStatus().isNotFound();
			guest.navigate(site + "/book/" + type);
			assertThat(guest.getByText("Тип встречи не найден")).isVisible();
			assertEquals("MEETING_TYPE_NOT_FOUND", json.readTree(replay(key, body, 404)).get("code").asString());
			client.get().uri("/api/bookings").exchange().expectStatus().isOk().expectBody().jsonPath("$.bookings").isEmpty();
		}
	}

	private byte[] replay(String key, String body, int status) {
		return client.post().uri("/api/bookings").header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON).body(body).exchange().expectStatus().isEqualTo(status)
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult().getResponseBody();
	}

	private Page guest(Browser browser) {
		return browser.newPage(new Browser.NewPageOptions().setTimezoneId("Europe/Belgrade"));
	}

	private Page openEmptyCalendar(Browser browser) {
		client.get().uri("/api/meeting-types").exchange().expectStatus().isOk().expectBody().jsonPath("$").isEmpty();
		client.get().uri("/api/bookings").exchange().expectStatus().isOk().expectBody().jsonPath("$.bookings").isEmpty();
		var owner = browser.newPage();
		assertEquals(200, owner.navigate(site + "/admin").status());
		assertThat(owner.getByText("Предстоящих встреч нет")).isVisible();
		owner.getByText("Типы встреч").click();
		return owner;
	}

	private String createType(Page owner, String title, int minutes) {
		owner.getByLabel("Название").fill(title);
		owner.getByLabel("Описание").fill("Учебный звонок");
		owner.getByLabel(minutes + " минут").check();
		var post = owner.waitForResponse(r -> r.request().method().equals("POST")
				&& r.url().equals(site + "/api/meeting-types"), () -> owner.getByText("Создать тип встречи").click());
		assertEquals(201, post.status());
		assertThat(owner.getByText(title)).isVisible();
		return JsonMapper.shared().readTree(post.body()).get("id").asString();
	}

	private LocalDate availableDay(String type) {
		var result = client.get().uri("/api/meeting-types/" + type + "/slots").exchange().expectStatus().isOk()
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
		var window = JsonMapper.shared().readTree(result.getResponseBody());
		var today = OffsetDateTime.parse(window.get("windowStart").asString()).toLocalDate();
		return window.get("slots").valueStream()
				.filter(slot -> slot.get("status").asString().equals("AVAILABLE"))
				.map(slot -> OffsetDateTime.parse(slot.get("start").asString()))
				.filter(start -> start.toLocalTime().equals(LocalTime.of(10, 0)))
				.map(OffsetDateTime::toLocalDate).filter(day -> day.isAfter(today)).findFirst().orElseThrow();
	}
}
