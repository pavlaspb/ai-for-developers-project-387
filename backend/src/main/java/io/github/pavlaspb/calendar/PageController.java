package io.github.pavlaspb.calendar;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
class PageController {
	@GetMapping({"/book", "/book/{id}", "/admin"})
	String application() {
		return "forward:/index.html";
	}
}
