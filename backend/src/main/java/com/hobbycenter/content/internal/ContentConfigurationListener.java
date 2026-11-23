package com.hobbycenter.content.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.ConfigurationEvents.SchemaPublished;

/** Reacciona a cambios de Configuration que afectan a los items. */
@Component
class ContentConfigurationListener {

	private static final Logger log = LoggerFactory.getLogger(ContentConfigurationListener.class);

	private final ItemService items;

	ContentConfigurationListener(ItemService items) {
		this.items = items;
	}

	/** Una versión nueva del schema puede cambiar qué atributos son {@code searchable}. */
	@ApplicationModuleListener
	void on(SchemaPublished e) {
		int count = items.reindexType(e.contentTypeId());
		log.info("Reindexed {} items of content type {} after publishing schema v{}", count, e.contentTypeId(), e.version());
	}

}
