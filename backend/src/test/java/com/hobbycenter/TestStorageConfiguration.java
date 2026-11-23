package com.hobbycenter;

import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.hobbycenter.files.ObjectStorage;

/** Sustituye S3 por un almacenamiento en memoria para los tests. */
@TestConfiguration(proxyBeanMethods = false)
public class TestStorageConfiguration {

	@Bean
	@Primary
	InMemoryObjectStorage inMemoryObjectStorage() {
		return new InMemoryObjectStorage();
	}

	public static class InMemoryObjectStorage implements ObjectStorage {

		private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

		@Override
		public void put(String bucket, String key, byte[] content, String contentType) {
			objects.put(bucket + "/" + key, content);
		}

		@Override
		public URI presignedGet(String bucket, String key, Duration validity) {
			return URI.create("http://storage.test/" + bucket + "/" + key + "?expires=" + validity.toSeconds());
		}

		@Override
		public void delete(String bucket, String key) {
			objects.remove(bucket + "/" + key);
		}

		@Override
		public byte[] get(String bucket, String key) {
			byte[] content = objects.get(bucket + "/" + key);
			if (content == null) {
				throw new IllegalStateException("No such object: " + key);
			}
			return content;
		}

		public boolean contains(String bucket, String key) {
			return objects.containsKey(bucket + "/" + key);
		}

	}

}
