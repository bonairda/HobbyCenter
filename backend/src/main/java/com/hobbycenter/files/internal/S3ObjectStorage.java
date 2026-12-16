package com.hobbycenter.files.internal;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.hobbycenter.files.ObjectStorage;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** {@link ObjectStorage} sobre la API S3 (SeaweedFS en local, ADR-009). */
class S3ObjectStorage implements ObjectStorage, AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(S3ObjectStorage.class);

	private final S3Client client;

	private final S3Presigner presigner;

	private final boolean createBucket;

	private final AtomicBoolean bucketChecked = new AtomicBoolean();

	S3ObjectStorage(FilesProperties props) {
		AwsCredentialsProvider credentials = credentials(props);
		Region region = Region.of(props.region());
		S3Configuration pathStyle = S3Configuration.builder().pathStyleAccessEnabled(true).build();
		var clientBuilder = S3Client.builder().region(region).credentialsProvider(credentials);
		var presignerBuilder = S3Presigner.builder().region(region).credentialsProvider(credentials);
		if (hasText(props.endpoint())) {
			URI endpoint = URI.create(props.endpoint());
			URI publicEndpoint = hasText(props.publicEndpoint()) ? URI.create(props.publicEndpoint()) : endpoint;
			clientBuilder.endpointOverride(endpoint).serviceConfiguration(pathStyle);
			presignerBuilder.endpointOverride(publicEndpoint).serviceConfiguration(pathStyle);
		}
		this.client = clientBuilder.build();
		this.presigner = presignerBuilder.build();
		this.createBucket = props.createBucket();
	}

	private static boolean hasText(String s) {
		return s != null && !s.isBlank();
	}

	private static AwsCredentialsProvider credentials(FilesProperties props) {
		if (hasText(props.accessKey())) {
			return StaticCredentialsProvider.create(AwsBasicCredentials.create(props.accessKey(), props.secretKey()));
		}
		// SeaweedFS local sin autenticación acepta cualquier firma, pero las URLs
		// firmadas necesitan credenciales (no sirven las anónimas).
		return hasText(props.endpoint())
				? StaticCredentialsProvider.create(AwsBasicCredentials.create("local", "local-secret"))
				: DefaultCredentialsProvider.builder().build();
	}

	@Override
	public void put(String bucket, String key, byte[] content, String contentType) {
		ensureBucket(bucket);
		client.putObject(b -> b.bucket(bucket).key(key).contentType(contentType).contentLength((long) content.length),
				RequestBody.fromBytes(content));
	}

	@Override
	public URI presignedGet(String bucket, String key, Duration validity) {
		return URI.create(presigner
			.presignGetObject(r -> r.signatureDuration(validity).getObjectRequest(g -> g.bucket(bucket).key(key)))
			.url()
			.toString());
	}

	@Override
	public void delete(String bucket, String key) {
		client.deleteObject(b -> b.bucket(bucket).key(key));
	}

	@Override
	public byte[] get(String bucket, String key) {
		return client.getObjectAsBytes(b -> b.bucket(bucket).key(key)).asByteArray();
	}

	private void ensureBucket(String bucket) {
		if (!createBucket || bucketChecked.get()) {
			return;
		}
		try {
			client.headBucket(b -> b.bucket(bucket));
		}
		catch (NoSuchBucketException ex) {
			log.info("Creando el bucket {}", bucket);
			client.createBucket(b -> b.bucket(bucket));
		}
		bucketChecked.set(true);
	}

	@Override
	public void close() {
		client.close();
		presigner.close();
	}

}
