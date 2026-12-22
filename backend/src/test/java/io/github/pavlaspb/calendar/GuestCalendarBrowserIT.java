package io.github.pavlaspb.calendar;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import io.github.pavlaspb.calendar.model.MeetingType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.json.JsonMapper;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class GuestCalendarBrowserIT {
	@LocalServerPort
	int port;

	@TestBean
	Clock clock;

	static MutableClock clock() {
		return new MutableClock("2027-02-20T07:00:00Z");
	}

	@Test
	void selectsAndBooksLastSlotOnFifteenthLocalDateInTokyo(@Autowired CalendarStore calendar) {
		var type = new MeetingType(UUID.randomUUID(), "Разбор", "Ревью проекта",
				MeetingType.DurationMinutesEnum.NUMBER_45);
		calendar.addMeetingType(type);
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var page = browser.newPage(new Browser.NewPageOptions()
					.setTimezoneId("Asia/Tokyo").setViewportSize(375, 820));
			page.clock().setFixedTime(clock.millis());
			var url = "http://127.0.0.1:" + port + "/book";
			page.navigate(url);
			page.getByText("Выбрать время").click();
			assertThat(page).hasURL(url + "/" + type.id());
			assertThat(page.getByText("Asia/Tokyo")).isVisible();
			page.reload();
			assertThat(page.getByText("Ревью проекта")).isVisible();
			assertThat(page.getByText("45 минут")).isVisible();
			page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("6 марта 2027")).click();
			var slot = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("01:15–02:00"));
			slot.click();
			assertThat(slot).hasAttribute("aria-pressed", "true");
			assertThat(page.getByRole(AriaRole.STATUS)).containsText("01:15–02:00");
			var form = page.getByRole(AriaRole.FORM);
			assertThat(form).containsText("Разбор");
			assertThat(form).containsText("6 марта 2027");
			assertThat(form).containsText("01:15–02:00");
			assertThat(form).containsText("Asia/Tokyo");
			assertThat(form).containsText("Используйте вымышленные имя и адрес электронной почты");
			assertEquals(true, page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"));

			form.getByLabel("Имя или псевдоним").fill("Лиса");
			form.getByLabel("Email").fill("fox@example.org");
			form.getByLabel("Комментарий").fill("Обсудим проект");
			var response = page.waitForResponse(r -> r.url().endsWith("/api/bookings")
					&& r.request().method().equals("POST"), () -> form.getByText("Подтвердить запись").click());
			assertEquals(201, response.status());
			var result = JsonMapper.shared().readTree(response.body());
			assertEquals(type.id().toString(), result.get("meetingTypeId").asString());
			assertEquals(Instant.parse("2027-03-05T16:15:00Z"), OffsetDateTime.parse(result.get("start").asString()).toInstant());
			assertEquals(Instant.parse("2027-03-05T17:00:00Z"), OffsetDateTime.parse(result.get("end").asString()).toInstant());
			assertThat(page.getByText("Запись подтверждена")).isVisible();
			assertThat(page.getByText(result.get("title").asString())).isVisible();
			assertThat(page.getByText("6 марта 2027")).isVisible();
			assertThat(page.getByText("01:15–02:00")).isVisible();
			assertThat(page.getByText("Asia/Tokyo")).isVisible();
			assertEquals(true, page.evaluate("document.documentElement.scrollWidth <= window.innerWidth"));
			page.getByText("В каталог").click();
			assertThat(page).hasURL(url);
		}
	}

	@Test
	void showsSlotsAfterMidnightClockChangeInSantiago(@Autowired CalendarStore calendar) {
		((MutableClock) clock).set("2027-09-01T06:00:00Z");
		var type = new MeetingType(UUID.randomUUID(), "Разбор", "Ревью проекта",
				MeetingType.DurationMinutesEnum.NUMBER_45);
		calendar.addMeetingType(type);
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var page = browser.newPage(new Browser.NewPageOptions().setTimezoneId("America/Santiago"));
			page.clock().setFixedTime(clock.millis());
			page.navigate("http://127.0.0.1:" + port + "/book/" + type.id());
			var monday = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("6 сентября 2027"));
			assertThat(monday).isEnabled();
			monday.click();
			assertThat(page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("04:00–04:45"))).isEnabled();
		}
	}
}
