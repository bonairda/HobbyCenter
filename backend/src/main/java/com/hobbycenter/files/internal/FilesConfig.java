package com.hobbycenter.files.internal;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.hobbycenter.files.ObjectStorage;

@Configuration(proxyBeanMethods = false)
class FilesConfig {

	/** Los tests sustituyen el almacenamiento por uno en memoria. */
	@Bean
	@ConditionalOnMissingBean(ObjectStorage.class)
	ObjectStorage objectStorage(FilesProperties props) {
		return new S3ObjectStorage(props);
	}

}
