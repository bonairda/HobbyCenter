package com.hobbycenter.collection.internal;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.MoneyService.CollectionMoneyView;
import com.hobbycenter.collection.internal.MoneyService.Period;
import com.hobbycenter.entitlements.RequiresFeature;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

/** Gastos y valor de mi colección por semanas, meses o años (ADR-194). */
@RestController
@RequestMapping("/api/v1/me/money")
class MoneyController {

	private final MoneyService money;

	private final HobbyRules rules;

	MoneyController(MoneyService money, HobbyRules rules) {
		this.money = money;
		this.rules = rules;
	}

	/**
	 * @param hobby slug; sin él, todos juntos
	 * @param part juego o categoría de ese hobby (ADR-256); sin él, todo el hobby
	 * @param at un día del periodo que se quiere mirar; sin él, el de ahora
	 */
	@GetMapping
	@RequiresFeature("stats.advanced")
	CollectionMoneyView getMyMoney(@RequestParam(required = false) String hobby,
			@RequestParam(required = false) String part,
			@RequestParam(defaultValue = "MONTH") Period period, @RequestParam(required = false) LocalDate at) {
		UUID hobbyId = hobby == null || hobby.isBlank() ? null
				: rules.activeHobby(hobby).orElseThrow(() -> ApiException.notFound("Hobby not found")).id();
		return money.of(CurrentUser.id(), hobbyId, part == null || part.isBlank() ? null : part, period, at);
	}

}
