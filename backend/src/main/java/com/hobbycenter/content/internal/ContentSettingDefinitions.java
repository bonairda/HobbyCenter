package com.hobbycenter.content.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SettingDefinitions;

/** Ajustes del catálogo (ADR-090, ADR-187). */
@Component
class ContentSettingDefinitions implements SettingDefinitions {

	@Override
	public List<SettingDefinition> definitions() {
		return List.of(new SettingDefinition(MarketPrices.MIN_CENTS, "catalog", SettingType.INTEGER, 0, 10_000, null, 10));
	}

}
