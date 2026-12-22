package com.hobbycenter.collection;

import java.util.Collection;
import java.util.UUID;

/** Items cuyo precio hay que seguir cada noche aunque nadie los tenga ya en la colección (ADR-203). */
public interface PriceWatch {

	Collection<UUID> watchedItems();

}
