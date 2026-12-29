package com.hospital.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.HospitalApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.MountableFile;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MySQL + Redis 端到端集成测试：管理端放号预热 → prepare → 下单（含幂等重放）
 * → 支付 → 余量 DB/Redis 一致 → 退号回补。
 * <p>
 * 说明：RocketMQ 通过 hospital.mq.enabled=false 关闭，使用日志降级发送器；
 * 定时任务初始延迟调大，避免测试期间干扰数据。
 */
@Testcontainers
@SpringBootTest(classes = HospitalApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("it")
class RegistrationFlowIT {

    private static final String PASSWORD_MD5 = "e10adc3949ba59abbe56e057f20f883e";

    /** Testcontainers 2.x 的 MySQLContainer 不是泛型类。 */
    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.0")
            .withDatabaseName("hospital")
            .withUsername("test")
            .withPassword("test")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/schema.sql"),
                    "/docker-entrypoint-initdb.d/01-schema.sql")
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("db/it-seed.sql"),
                    "/docker-entrypoint-initdb.d/02-seed.sql");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:mysql://" + MYSQL.getHost() + ":"
                + MYSQL.getMappedPort(3306)
                + "/hospital?useUnicode=true&characterEncoding=utf8&useSSL=false"
                + "&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true");
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    MockMvc mockMvc;

    @Autowired
    ObjectMapper objectMapper;

    @Test
    void bookingAndCancelFlowUsesRealMysqlAndRedis() throws Exception {
        String patient = login("13800138000");
        String admin = login("13900139000");

        mockMvc.perform(post("/api/v1/admin/schedules/9001/open")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.stockInRedis").value(3));

        String prepareBody = mockMvc.perform(post("/api/v1/registrations/prepare")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"scheduleId\":9001}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(prepareBody).at("/data/token").asText();
        String idempotentKey = UUID.randomUUID().toString();
        String createBody = """
                {"scheduleId":9001,"token":"%s","idempotentKey":"%s"}
                """.formatted(token, idempotentKey);

        String orderNo = null;
        for (int i = 0; i < 2; i++) {
            MvcResult create = mockMvc.perform(post("/api/v1/registrations")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.status").value("PENDING_PAY"))
                    .andReturn();
            String current = objectMapper.readTree(create.getResponse().getContentAsString())
                    .at("/data/orderNo").asText();
            if (orderNo == null) {
                orderNo = current;
            } else {
                assertThat(current).isEqualTo(orderNo);
            }
        }

        mockMvc.perform(post("/api/v1/registrations/{orderNo}/pay", orderNo)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payChannel\":\"MOCK\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PAID"))
                .andExpect(jsonPath("$.data.queueNo").value(1));

        mockMvc.perform(get("/api/v1/schedules/9001/stock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.availableSlots").value(2))
                .andExpect(jsonPath("$.data.dbAvailable").value(2))
                .andExpect(jsonPath("$.data.redisAvailable").value(2))
                .andExpect(jsonPath("$.data.diff").value(0));

        mockMvc.perform(post("/api/v1/registrations/{orderNo}/cancel", orderNo)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + patient)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"SCHEDULE_CONFLICT\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REFUNDED"))
                .andExpect(jsonPath("$.data.stockRestored").value(true));

        mockMvc.perform(get("/api/v1/schedules/9001/stock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.availableSlots").value(3))
                .andExpect(jsonPath("$.data.dbAvailable").value(3))
                .andExpect(jsonPath("$.data.redisAvailable").value(3))
                .andExpect(jsonPath("$.data.diff").value(0));
    }

    private String login(String phone) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"password\":\"" + PASSWORD_MD5 + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .at("/data/token").asText();
    }
}
