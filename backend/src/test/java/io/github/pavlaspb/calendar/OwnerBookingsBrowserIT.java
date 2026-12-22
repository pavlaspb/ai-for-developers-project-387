package io.github.pavlaspb.calendar;

import java.nio.file.Path;
import java.time.Clock;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.json.JsonMapper;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@DirtiesContext
class OwnerBookingsBrowserIT {
	@TestBean Clock clock;

	static MutableClock clock() {
		return new MutableClock("2027-03-05T07:00:00Z");
	}

	@Test
	void guestConfirmsInTokyoAndOwnerFindsCallsByGuestInBelgrade(@LocalServerPort int port) {
		String site = "http://127.0.0.1:" + port;
		var json = JsonMapper.shared();
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var owner = browser.newPage(new Browser.NewPageOptions()
					.setTimezoneId("Asia/Tokyo").setViewportSize(375, 820));
			owner.context().tracing().start(new Tracing.StartOptions()
					.setScreenshots(true).setSnapshots(true));
			owner.clock().setFixedTime(clock.millis());
			owner.navigate(site + "/admin");
			assertThat(owner.getByText("Предстоящих встреч нет")).isVisible();
			owner.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Типы встреч")).click();
			owner.getByLabel("Название").fill("Знакомство");
			owner.getByLabel("Описание").fill("Вводный звонок");
			owner.getByText("Создать тип встречи").click();
			assertThat(owner.getByText("Скопировать ссылку")).isVisible();

			var guest = browser.newPage(new Browser.NewPageOptions().setTimezoneId("Asia/Tokyo"));
			guest.clock().setFixedTime(clock.millis());
			guest.navigate(site);
			guest.getByText("Записаться на звонок").click();
			assertThat(guest).hasURL(site + "/book");
			assertThat(guest.getByText("Знакомство")).isVisible();
			assertThat(guest.getByText("30 минут")).isVisible();
			guest.getByText("Выбрать время").click();
			guest.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("6 марта 2027 г.").setExact(true)).click();
			guest.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("01:15–01:45")).click();
			var form = guest.getByRole(AriaRole.FORM);
			form.getByLabel("Имя или псевдоним").fill("Лиса");
			form.getByLabel("Email").fill("fox@example.org");
			form.getByLabel("Комментарий").fill("Обсудим проект");
			var post = guest.waitForResponse(r -> r.url().endsWith("/api/bookings")
					&& r.request().method().equals("POST"), () -> form.getByText("Подтвердить запись").click());
			assertEquals(201, post.status());
			var confirmation = json.readTree(post.body());
			assertThat(guest.getByText("Запись подтверждена")).isVisible();
			assertThat(guest.getByText("6 марта 2027")).isVisible();
			assertThat(guest.getByText("01:15–01:45")).isVisible();
			assertThat(guest.getByText("Asia/Tokyo")).isVisible();

			var list = owner.waitForResponse(site + "/api/bookings", () ->
					owner.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Встречи").setExact(true)).click());
			assertEquals(200, list.status());
			var bookings = json.readTree(list.body()).get("bookings");
			assertEquals(1, bookings.size());
			assertEquals(confirmation.get("id"), bookings.get(0).get("id"));
			assertEquals("2027-03-05T17:15:00+01:00", bookings.get(0).get("start").asString());
			assertEquals("2027-03-05T17:45:00+01:00", bookings.get(0).get("end").asString());
			assertThat(owner.getByText("Europe/Belgrade")).isVisible();
			assertThat(owner.getByText("5 марта 2027")).isVisible();
			var row = owner.getByRole(AriaRole.LISTITEM);
			assertThat(row).hasCount(1);
			assertThat(row).containsText("17:15–17:45");
			assertThat(row).containsText("Знакомство");
			assertThat(row).containsText("Лиса");
			var details = owner.waitForResponse(site + "/api/bookings/" + confirmation.get("id").asString(),
					() -> row.getByText("Подробнее").click());
			assertEquals(200, details.status());
			assertThat(row).containsText("fox@example.org");
			assertThat(row).containsText("Обсудим проект");
			assertEquals(true, owner.evaluate("document.documentElement.scrollWidth <= window.innerWidth"));

			guest.navigate(site + "/book");
			guest.getByText("Выбрать время").click();
			guest.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("6 марта 2027 г.").setExact(true)).click();
			guest.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("00:15–00:45")).click();
			form.getByLabel("Имя или псевдоним").fill("Сова");
			form.getByLabel("Email").fill("owl@example.org");
			form.getByLabel("Комментарий").fill("Вопросы по встрече");
			form.getByText("Подтвердить запись").click();
			assertThat(guest.getByText("Запись подтверждена")).isVisible();

			owner.getByText("Обновить").click();
			assertThat(row).hasCount(2);
			var search = owner.getByLabel("Поиск по имени гостя");
			search.fill("  оВ  ");
			assertThat(row).hasCount(1);
			assertThat(row).containsText("Сова");
			assertThat(owner.getByText("Лиса")).hasCount(0);
			row.getByText("Подробнее").click();
			assertThat(row).containsText("owl@example.org");
			assertThat(row).containsText("Вопросы по встрече");
			assertThat(search).hasValue("  оВ  ");

			owner.getByText("Обновить").click();
			assertThat(search).hasValue("");
			assertThat(row).hasCount(2);
			assertThat(owner.getByText("Лиса")).isVisible();
			assertThat(owner.getByText("Сова")).isVisible();
			owner.context().tracing().stop(new Tracing.StopOptions()
					.setPath(Path.of("target", "owner-bookings-trace.zip")));
		}
	}
}
