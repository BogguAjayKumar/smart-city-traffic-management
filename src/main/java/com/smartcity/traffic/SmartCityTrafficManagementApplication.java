package com.smartcity.traffic;

import com.smartcity.traffic.config.TrafficProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(TrafficProperties.class)
public class SmartCityTrafficManagementApplication {

    public static void main(String[] args) {
        SpringApplication.run(SmartCityTrafficManagementApplication.class, args);
    }
}
