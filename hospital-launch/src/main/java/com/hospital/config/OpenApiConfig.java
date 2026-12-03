package com.hospital.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 文档配置。Apifox 导入地址：
 * http://localhost:8080/v3/api-docs
 * 分组：http://localhost:8080/v3/api-docs/patient
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI hospitalOpenApi() {
        return new OpenAPI().info(new Info()
                .title("医院挂号平台 API")
                .description("互联网医院预约挂号平台（限缩版）")
                .version("v1.0"));
    }

    @Bean
    public GroupedOpenApi patientApi() {
        return GroupedOpenApi.builder()
                .group("patient")
                .pathsToMatch("/api/v1/**")
                .build();
    }
}
