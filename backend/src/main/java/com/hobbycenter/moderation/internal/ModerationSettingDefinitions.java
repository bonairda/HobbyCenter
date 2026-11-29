package com.hobbycenter.moderation.internal;

import java.util.List;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.admin.SettingDefinitions;

/** Ajustes del antispam (ADR-084, ADR-090). */
@Component
class ModerationSettingDefinitions implements SettingDefinitions {

	@Override
	public List<SettingDefinition> definitions() {
		return List.of(
				new SettingDefinition(ContentGuardService.ENABLED, "moderation", SettingType.BOOLEAN, null, null, null, 10),
				new SettingDefinition(ContentGuardService.NEW_ACCOUNT_DAYS, "moderation", SettingType.INTEGER, 0, 90, null,
						20),
				new SettingDefinition(ContentGuardService.FIRST_REVIEWS, "moderation", SettingType.INTEGER, 0, 50, null, 30),
				new SettingDefinition(ContentGuardService.HOURLY_LIMITS, "moderation", SettingType.INTEGER_MAP, 1, 1000,
						List.of("POST", "COMMENT", "REVIEW", "LISTING", "REPLY", "MESSAGE"), 40),
				new SettingDefinition(ContentGuardService.BLOCKED, "moderation", SettingType.DOMAIN_LIST, null, null, null,
						50),
				new SettingDefinition(ContentGuardService.SUSPICIOUS, "moderation", SettingType.DOMAIN_LIST, null, null,
						null, 60));
	}

}
