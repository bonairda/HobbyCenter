package com.hobbycenter.configuration;

import java.util.Set;
import java.util.UUID;

/** Qué hobbies tienen algo publicado en el catálogo (ADR-237). Lo implementa quien guarda los items. */
public interface HobbyContent {

	Set<UUID> hobbiesWithItems();

}
