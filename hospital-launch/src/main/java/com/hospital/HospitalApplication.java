package com.hospital;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 启动类放在 com.hospital 根包，默认扫描 com.hospital.**，
 * 所以 common 里的 @RestControllerAdvice、@Component 都能被扫到。
 */
@MapperScan({"com.hospital.api.user.mapper", "com.hospital.api.catalog.mapper",
        "com.hospital.api.registration.mapper", "com.hospital.admin.schedule.mapper"})
@SpringBootApplication
public class HospitalApplication {

    public static void main(String[] args) {
        SpringApplication.run(HospitalApplication.class, args);
    }
}
