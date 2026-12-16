package com.hobbycenter.collection.internal;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.collection.CollectionEvents.ItemAddedToCollection;

/** Al añadir algo a la colección se mira si completa algún set que se sigue (ADR-116). */
@Component
class SetListeners {

	private final SetService sets;

	SetListeners(SetService sets) {
		this.sets = sets;
	}

	@ApplicationModuleListener
	void on(ItemAddedToCollection e) {
		sets.itemAdded(e.userId(), e.itemId());
	}

}
