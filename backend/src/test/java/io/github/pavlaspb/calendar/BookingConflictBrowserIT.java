package io.github.pavlaspb.calendar;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Playwright;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.client.RestTestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.web.resources.static-locations=file:../frontend/dist/")
@AutoConfigureRestTestClient
@DirtiesContext
class BookingConflictBrowserIT {
	@LocalServerPort int port;
	@TestBean Clock clock;
	@Autowired RestTestClient client;

	static Clock clock() {
		return Clock.fixed(Instant.parse("2027-03-05T07:00:00Z"), ZoneOffset.UTC);
	}

	@Test
	void guestsResolveAnOverlapAcrossMeetingTypes(@Autowired CalendarStore store) {
		CatalogFixtures.populate(store);
		try (var playwright = Playwright.create(); var browser = playwright.chromium().launch()) {
			var options = new Browser.NewContextOptions().setTimezoneId("Europe/Belgrade");
			var a = browser.newContext(options).newPage();
			var b = browser.newContext(options).newPage();
			a.clock().setFixedTime(clock.millis());
			b.clock().setFixedTime(clock.millis());
			var site = "http://127.0.0.1:" + port;
			a.navigate(site + "/book/" + CatalogFixtures.INTRO);
			b.navigate(site + "/book/" + CatalogFixtures.REVIEW);
			var owner = browser.newContext(options).newPage();
			owner.clock().setFixedTime(clock.millis());
			new BookingJourney(site, client, owner, LocalDate.of(2027, 3, 5)).resolveConflict(a, b);
		}
	}
}
