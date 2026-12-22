package io.github.pavlaspb.calendar;

import java.util.List;
import java.util.UUID;

import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.json.JsonMapper;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@DirtiesContext
class OwnerTypesBrowserIT {
	@Test
	void sharesTheNewMeetingTypeAndGuestSeesItAfterReload(@LocalServerPort int port) {
		String site = "http://127.0.0.1:" + port;
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var guest = browser.newPage();
			guest.navigate(site + "/book");
			assertThat(guest.getByText("Пока нет доступных типов встреч")).isVisible();
			var owner = browser.newPage();
			owner.context().grantPermissions(List.of("clipboard-read", "clipboard-write"));
			assertEquals(200, owner.navigate(site + "/admin").status());
			owner.getByText("Типы встреч").click();
			owner.getByLabel("Название").fill("Знакомство");
			owner.getByLabel("Описание").fill("Вводный звонок");
			var response = owner.waitForResponse(
					r -> r.url().equals(site + "/api/meeting-types") && r.request().method().equals("POST"),
					() -> owner.getByText("Создать тип встречи").click());
			assertEquals(201, response.status());
			var id = UUID.fromString(JsonMapper.shared().readTree(response.body()).get("id").asString());
			owner.getByText("Скопировать ссылку").click();
			assertThat(owner.getByText("Ссылка скопирована")).isVisible();
			assertEquals(site + "/book/" + id, owner.evaluate("navigator.clipboard.readText()"));

			owner.setViewportSize(375, 800);
			owner.reload();
			owner.getByText("Типы встреч").click();
			owner.getByText("Скопировать ссылку").click();
			assertThat(owner.getByText("Ссылка скопирована")).isVisible();
			assertEquals(site + "/book/" + id, owner.evaluate("navigator.clipboard.readText()"));
			guest.reload();
			assertThat(guest.getByText("Знакомство")).isVisible();
			assertThat(guest.getByText("Вводный звонок")).isVisible();
			assertThat(guest.getByText("30 минут")).isVisible();
		}
	}
}
