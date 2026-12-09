package com.sarkarifit;

import com.sarkarifit.config.AppProperties;
import java.time.ZoneOffset;
import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class SarkariFitApplication {

    public static void main(String[] args) {
        // Ensure UTC default timezone before HikariCP/PostgreSQL JDBC initializes connections
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.UTC));
        SpringApplication.run(SarkariFitApplication.class, args);
    }
}
