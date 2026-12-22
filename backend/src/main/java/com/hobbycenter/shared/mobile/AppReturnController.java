package com.hobbycenter.shared.mobile;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** La app pregunta cómo acabó lo que empezó en el navegador del sistema (ADR-229). */
@RestController
class AppReturnController {

	private final AppReturns returns;

	AppReturnController(AppReturns returns) {
		this.returns = returns;
	}

	record AppReturnRequest(String state) {
	}

	/** @param path a dónde ir; null si aún no se sabe */
	record AppReturnView(String path) {
	}

	@PostMapping("/api/v1/auth/app-return")
	AppReturnView takeAppReturn(@RequestBody AppReturnRequest request) {
		return new AppReturnView(returns.take(request.state()).orElse(null));
	}

}
