package com.hobbycenter.shared.cache;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Recuerda un rato algo caro de calcular que es igual para todo el mundo (ADR-208). Al caducar, lo
 * vuelve a pedir uno solo y los demás siguen con lo anterior: nadie espera a otro, que dentro de una
 * transacción tendría una conexión ocupada mientras tanto.
 */
public final class ShortMemory<K, V> {

	private static final int MAX_KEYS = 200;

	private record Entry<V>(V value, long until, AtomicBoolean refreshing) {
	}

	private final long nanos;

	private final ConcurrentHashMap<K, Entry<V>> entries = new ConcurrentHashMap<>();

	/** @param duration cero: no recuerda nada */
	public ShortMemory(Duration duration) {
		this.nanos = duration.toNanos();
	}

	public V get(K key, Supplier<V> loader) {
		return get(key, loader, v -> true);
	}

	/** @param worth si merece la pena recordarlo; lo que no, se calcula cada vez */
	public V get(K key, Supplier<V> loader, Predicate<V> worth) {
		if (nanos <= 0) {
			return loader.get();
		}
		Entry<V> found = entries.get(key);
		if (found != null && (System.nanoTime() - found.until() < 0 || !found.refreshing().compareAndSet(false, true))) {
			return found.value();
		}
		try {
			V value = loader.get();
			if (entries.size() >= MAX_KEYS) {
				entries.clear();
			}
			if (worth.test(value)) {
				entries.put(key, new Entry<>(value, System.nanoTime() + nanos, new AtomicBoolean()));
			}
			else {
				entries.remove(key);
			}
			return value;
		}
		catch (RuntimeException ex) {
			if (found != null) {
				found.refreshing().set(false);
			}
			throw ex;
		}
	}

	public void clear() {
		entries.clear();
	}

}
