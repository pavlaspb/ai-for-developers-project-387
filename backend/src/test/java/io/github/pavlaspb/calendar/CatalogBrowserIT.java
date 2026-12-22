package io.github.pavlaspb.calendar;

import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.AriaRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class CatalogBrowserIT {
	@LocalServerPort
	int port;

	@Test
	void opensEmptyCatalogDirectly() {
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var page = browser.newPage();
			page.navigate("http://127.0.0.1:" + port + "/book");
			assertThat(page.getByText("Пока нет доступных типов встреч")).isVisible();
		}
	}

	@Test
	void guestComparesMeetingTypesFromHome(@Autowired CalendarStore calendar) {
		CatalogFixtures.populate(calendar);
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var page = browser.newPage();
			page.navigate("http://127.0.0.1:" + port + "/");
			page.getByText("Записаться на звонок").click();
			var cards = page.getByRole(AriaRole.LISTITEM);
			assertThat(cards).hasCount(2);
			assertThat(cards.first().getByRole(AriaRole.HEADING)).hasText("Знакомство");
			assertThat(cards.first()).containsText("Вводный звонок");
			assertThat(cards.first()).containsText("30 минут");
			assertThat(cards.last().getByRole(AriaRole.HEADING)).hasText("Разбор");
			assertThat(cards.last()).containsText("Обсудим проект и наметим следующие шаги.");
			assertThat(cards.last()).containsText("60 минут");
		}
	}
}
