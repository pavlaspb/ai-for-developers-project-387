package io.github.pavlaspb.calendar;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.options.AriaRole;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

record BookingJourney(String site, RestTestClient client, Page owner, LocalDate date) {
	private static final JsonMapper JSON = JsonMapper.shared();

	void resolveConflict(Page a, Page b) {
		fill(a, "10:30–11:00", "Лиса", "fox@example.org");
		fill(b, "10:00–11:00", "Волк", "wolf@example.org");
		var review = confirm(b, "10:00", "11:00");
		assertThat(a.getByLabel("Комментарий")).isFocused();
		assertThat(button(a, "10:30–11:00")).hasAttribute("aria-pressed", "true");

		var conflict = submit(a);
		assertEquals(409, conflict.status());
		assertEquals("SLOT_BUSY", JSON.readTree(conflict.body()).path("code").asString());
		assertThat(a.getByText("Это время уже заняли, выберите другое")).isVisible();
		assertThat(button(a, "10:30–11:00 Занято")).isDisabled();
		assertThat(button(a, "10:30–11:00 Занято")).hasAttribute("aria-pressed", "false");
		assertThat(button(a, "10:45–11:15 Занято")).isDisabled();
		assertThat(button(a, "11:00–11:30")).isEnabled();
		assertThat(button(a, "Подтвердить запись")).isDisabled();
		assertThat(a.getByLabel("Имя или псевдоним")).hasValue("Лиса");
		assertThat(a.getByLabel("Email")).hasValue("fox@example.org");
		assertThat(a.getByLabel("Комментарий")).hasValue("Обсудим проект");
		assertSchedule(review);

		button(a, "11:00–11:30").click();
		var intro = confirm(a, "11:00", "11:30");
		assertNotEquals(key(conflict), key(intro));
		assertSchedule(review, intro);
	}

	void fill(Page page, String interval, String name, String email) {
		button(page, date.format(DateTimeFormatter.ofPattern("d MMMM yyyy 'г.'", Locale.forLanguageTag("ru")))).click();
		button(page, interval).click();
		page.getByLabel("Имя или псевдоним").fill(name);
		page.getByLabel("Email").fill(email);
		page.getByLabel("Комментарий").fill("Обсудим проект");
	}

	private Locator button(Page page, String name) {
		return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
	}

	private Response submit(Page page) {
		return page.waitForResponse(r -> r.request().method().equals("POST") && r.url().endsWith("/api/bookings"),
				() -> button(page, "Подтвердить запись").click());
	}

	Response confirm(Page page, String start, String end) {
		var response = submit(page);
		assertEquals(201, response.status());
		var offset = date.atTime(10, 0).atZone(ZoneId.of("Europe/Belgrade")).getOffset();
		var confirmation = JSON.readTree(response.body());
		assertEquals(date + "T" + start + ":00" + offset, confirmation.path("start").asString());
		assertEquals(date + "T" + end + ":00" + offset, confirmation.path("end").asString());
		assertThat(page.getByText("Запись подтверждена")).isVisible();
		assertThat(page.getByText(start + "–" + end)).isVisible();
		return response;
	}

	private UUID key(Response response) {
		return UUID.fromString(response.request().headerValue("Idempotency-Key"));
	}

	void assertSchedule(Response... confirmations) {
		var result = client.get().uri("/api/bookings").exchange().expectStatus().isOk()
				.expectBody().consumeWith(OpenApiContract::assertResponse).returnResult();
		JsonNode bookings = JSON.readTree(result.getResponseBody()).path("bookings");
		assertEquals(confirmations.length, bookings.size());
		assertEquals(200, owner.navigate(site + "/admin").status());
		var rows = owner.getByRole(AriaRole.LISTITEM);
		assertThat(rows).hasCount(confirmations.length);
		for (int i = 0; i < confirmations.length; i++) {
			var response = confirmations[i];
			var confirmation = JSON.readTree(response.body());
			assertEquals(confirmation.path("id"), bookings.get(i).path("id"));
			assertThat(rows.nth(i)).containsText(confirmation.get("title").asString());
			assertThat(rows.nth(i)).containsText(bookings.get(i).get("guestName").asString());
			assertEquals(JSON.readTree(response.request().postData()).path("guestName"), bookings.get(i).path("guestName"));
		}
	}
}
