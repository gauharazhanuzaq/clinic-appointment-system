package kz.clinic.schedule;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ScheduleRoomServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ScheduleRoomServiceApplication.class, args);
    }
}
