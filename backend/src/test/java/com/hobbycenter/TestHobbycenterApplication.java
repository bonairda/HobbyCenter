package com.hobbycenter;

import org.springframework.boot.SpringApplication;

public class TestHobbycenterApplication {

	public static void main(String[] args) {
		SpringApplication.from(HobbycenterApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
