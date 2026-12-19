package com.hospital;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 启动类放在 com.hospital 根包，默认扫描 com.hospital.**，
 * 所以 common 里的 @RestControllerAdvice、@Component 都能被扫到。
 * <p>
 * @EnableScheduling 是给 OrderTimeoutScanner 用的：超时未支付订单的兜底扫描。
 * @EnableAsync 是给 WaitlistNotifyService 用的：退号/超时回补后的捡漏通知异步扫描。
 */
@EnableAsync
@EnableScheduling
@MapperScan({"com.hospital.api.user.mapper", "com.hospital.api.catalog.mapper",
        "com.hospital.api.registration.mapper", "com.hospital.api.waitlist.mapper",
        "com.hospital.admin.schedule.mapper", "com.hospital.admin.registration.mapper",
        "com.hospital.admin.reconcile.mapper"})
@SpringBootApplication
public class HospitalApplication {

    public static void main(String[] args) {
        SpringApplication.run(HospitalApplication.class, args);
    }
}
