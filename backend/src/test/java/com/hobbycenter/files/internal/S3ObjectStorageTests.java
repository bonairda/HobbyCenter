package com.hobbycenter.files.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

/** Dirección de las URLs firmadas (ADR-118). */
class S3ObjectStorageTests {

	@Test
	void signsWithThePublicEndpointWhenTheStoreIsInternal() {
		assertThat(signedUrl("https://hobbies.example.com"))
			.hasToString("https://hobbies.example.com/bucket/avatar/a.png");
	}

	@Test
	void signsWithTheEndpointByDefault() {
		assertThat(signedUrl("")).hasToString("http://s3:8333/bucket/avatar/a.png");
	}

	private static URI signedUrl(String publicEndpoint) {
		var props = new FilesProperties("http://s3:8333", publicEndpoint, "us-east-1", "bucket", "key", "secret", false,
				DataSize.ofMegabytes(5), Duration.ofHours(1), Duration.ZERO, 60, Duration.ofHours(24));
		S3ObjectStorage storage = new S3ObjectStorage(props);
		try {
			URI url = storage.presignedGet("bucket", "avatar/a.png", Duration.ofMinutes(5));
			assertThat(url.getQuery()).contains("X-Amz-Signature");
			return URI.create(url.toString().split("\\?")[0]);
		}
		finally {
			storage.close();
		}
	}

}
