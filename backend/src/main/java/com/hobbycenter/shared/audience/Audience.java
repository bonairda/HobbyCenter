package com.hobbycenter.shared.audience;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.hobbycenter.shared.audience.AudienceSegments.SegmentInfo;
import com.hobbycenter.shared.web.ApiException;

/** Junta los segmentos que aporta cada módulo (ADR-091). */
@Component
public class Audience {

	/** Un segmento elegido: clave y, si lo pide, parámetro (slug del hobby, idioma). */
	public record Segment(String key, String param) {
	}

	private final List<AudienceSegments> sources;

	Audience(List<AudienceSegments> sources) {
		this.sources = sources;
	}

	public List<SegmentInfo> segments() {
		return sources.stream()
			.flatMap(s -> s.segments().stream())
			.sorted(java.util.Comparator.comparingInt(SegmentInfo::order))
			.toList();
	}

	/** Personas activas que están en todos los segmentos (sin segmentos: todas). */
	public Set<UUID> resolve(List<Segment> segments) {
		Set<UUID> out = new HashSet<>(members(new Segment("ALL", null)));
		for (Segment s : segments) {
			if (!"ALL".equals(s.key())) {
				out.retainAll(members(s));
			}
		}
		return out;
	}

	public boolean contains(Segment s, UUID userId) {
		for (AudienceSegments source : sources) {
			Optional<Boolean> r = source.contains(s.key(), s.param(), userId);
			if (r.isPresent()) {
				return r.get();
			}
		}
		throw ApiException.badRequest("unknown-segment", "Unknown segment: " + s.key());
	}

	/** ¿Está en todos? Sin segmentos, sí. */
	public boolean includes(List<Segment> segments, UUID userId) {
		return segments.stream().allMatch(s -> contains(s, userId));
	}

	private Set<UUID> members(Segment s) {
		for (AudienceSegments source : sources) {
			Optional<Set<UUID>> r = source.members(s.key(), s.param());
			if (r.isPresent()) {
				return r.get();
			}
		}
		throw ApiException.badRequest("unknown-segment", "Unknown segment: " + s.key());
	}

}
