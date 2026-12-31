# hospital-registration

> 互联网医院预约挂号平台。
> 核心目标：**号源高并发抢号不超卖** + **挂号单状态最终一致**。

## 技术栈

| 层 | 选型 |
|---|---|
| 语言 / 框架 | JDK 17 / Spring Boot 3.2.12 |
| 数据库 | MySQL 8.0（InnoDB / utf8mb4） |
| 缓存 | Redis 7（Lua 原子预扣、库存预热/回补、候补 ZSet、就诊序号） |
| 消息 | RocketMQ 5.3.1（30min 延迟消息超时取消 + 扫表兜底） |
| ORM | MyBatis-Plus 3.5.7 |
| 鉴权 | JWT（jjwt 0.12.6）+ 拦截器 + Redis 黑名单 |
| 监控 | Micrometer + Prometheus + Grafana（`/actuator/prometheus`） |
| 接口文档 | springdoc 2.3.0（`/v3/api-docs`）+ Apifox |
| 压测 | JMeter 5.6.3（全链路 1000 用户参数化） |
| 前端 | Vue 3 + Vite + Element Plus + Axios（3 页面：号源列表 / 抢号 / 我的预约） |
| 部署 | Docker Compose（MySQL / Redis / RocketMQ / app）+ Nginx |

> 原计划的 Knife4j 已移除：文档由 springdoc 直接输出 OpenAPI，Apifox 导入后做调试与自动化测试，少一层 UI 依赖和版本冲突。

## 模块结构

```
hospital-parent
├── hospital-common    统一响应、异常处理、TraceId、JWT、脱敏、枚举
├── hospital-domain    领域模型与状态机（零框架依赖）
├── hospital-api       患者端接口：认证 / 用户 / 科室 / 医生 / 号源 / 抢号 / 候补
├── hospital-admin     管理端接口（放号预热 / 爽约登记 / 库存对账）
└── hospital-launch    启动模块、数据源、MyBatis-Plus、OpenAPI 配置
```

## 已实现

| 模块 | 能力 |
|---|---|
| 认证 | 登录（JWT 签发）、登出（jti 写 Redis 黑名单） |
| 用户 | 个人信息（手机号/姓名/身份证脱敏）、实名认证（18 位校验位 + 唯一索引） |
| 科室 | 科室列表 |
| 医生 | 科室下医生、医生排班（日期区间 ≤14 天） |
| 号源 | 分页查询（科室/医生/日期/号别/仅看有号）、详情 |
| 挂号 | prepare 凭证、下单、模拟支付、取消/退号、我的挂号单分页查询（`GET /api/v1/registrations`） |
| 候补 / 捡漏 | Redis ZSet 候补队列；退号、取消、超时取消回补库存后推送捡漏通知（5 分钟窗口，轮询 `GET /waitlist/notifications`） |
| 管理端 | 放号预热（`DRAFT → OPEN`）、标记爽约（`NO_SHOW` + 黑名单自动判定 + 信用分）、库存对账与修复（`/admin/**`，仅管理员） |
| 稳定性 | Sentinel 接口级/热点参数限流、慢调用熔断；Redis / DB 等基础设施异常统一 42900 降级，抢号链路 fail-closed |
| 可观测 / 对账 | Micrometer + Prometheus + Grafana 面板与告警规则；对账 Job 两轮确认后自动修复 Redis 并写 `reconcile_record` |
| 压测 | JMeter 全链路脚本：登录 → 查号 → prepare → 抢号 → 支付，1000 用户参数化，JSON 提取 + 业务断言 |
| 前端 | Vue3 3 页面：号源列表、抢号（轮询余量/支付/取消）、我的预约（支付/取消/退号） |
| 部署 | `docker-compose.prod.yml` 6 服务 + Nginx 反向代理，支持环境变量注入，详见 [部署与前端说明](docs/10-部署与前端.md) |
| 基础设施 | 统一响应、全局异常、TraceId、错误码、参数校验、分页 |

## 接口速览

| 方法 | 路径 | 鉴权 | 说明 |
|---|---|---|---|
| POST | `/api/v1/auth/login` | 否 | 登录 |
| POST | `/api/v1/auth/logout` | 是 | 登出 |
| GET | `/api/v1/users/me` | 是 | 当前用户信息 |
| PUT | `/api/v1/users/me/realname` | 是 | 实名认证 |
| GET | `/api/v1/departments` | 否 | 科室列表 |
| GET | `/api/v1/departments/{id}/doctors` | 否 | 科室下医生 |
| GET | `/api/v1/doctors/{id}/schedules` | 否 | 医生排班 |
| GET | `/api/v1/schedules` | 否 | 号源分页 |
| GET | `/api/v1/schedules/{id}` | 否 | 号源详情 |
| POST | `/api/v1/registrations/prepare` | 是 | 抢号前置校验 + 一次性凭证 |
| POST | `/api/v1/registrations` | 是 | 创建挂号单 |
| POST | `/api/v1/registrations/{orderNo}/pay` | 是 | 模拟支付 |
| POST | `/api/v1/registrations/{orderNo}/cancel` | 是 | 取消/退号 |
| GET | `/api/v1/registrations` | 是 | 我的挂号单分页 |
| GET | `/api/v1/ping` | 否 | 连通性探针 |

完整 24 个接口（含号源余量、候补/捡漏、管理端）见 [接口文档](docs/plan/医院挂号平台-接口文档.md)；运行时定义启动后访问：

- OpenAPI JSON：<http://localhost:8080/v3/api-docs>
- Swagger UI：<http://localhost:8080/swagger-ui.html>

## 架构与演示

![系统架构图](docs/img/architecture.png)

- 分层：Vue3 三页面 + Nginx → Spring Boot 单体多模块 → MySQL / Redis / RocketMQ → Actuator + Prometheus + Grafana；
- 核心设计：Redis Lua 原子预扣防超卖、MySQL 唯一索引兜底、RocketMQ 延迟消息 + 扫表兜底超时取消、对账 Job 修复库存、Sentinel 限流/熔断与 42900 降级；
- 详细架构、核心链路、设计决策与 3 分钟演示脚本见 [架构与演示说明](docs/11-架构与演示说明.md)，架构图源文件 `docs/img/architecture.mmd`。

### Gate 2 验收状态（截至 12/31 / v1.0）

| 验收项 | 状态 | 说明 |
|---|---|---|
| 优化前 vs 优化后对比表 | ✅ 已完成 | [压测前后对比报告](docs/08-压测前后对比报告.md) |
| 架构图 | ✅ 已完成 | `docs/img/architecture.png`，本文上方已嵌入 |
| 3 分钟演示视频 | ⏳ 暂缓录制 | 演示脚本见 [架构与演示说明](docs/11-架构与演示说明.md) 第 4 节 |
| 可直接访问的 demo 地址 | ⏳ 待部署/本机穿透 | 生产 Compose 6 服务栈已在本地验证，部署步骤见 [部署与前端说明](docs/10-部署与前端.md) |

## v1.0 发布（2026-12-31）

- 版本 tag：`v1.0`
- 发布说明：[v1.0 发布说明](docs/14-v1.0发布说明.md)
- GitHub Release：<https://github.com/King440314/hospital-registration/releases/tag/v1.0>
- Gate 3：README / 架构图 / 压测报告 / Release 已完成，简历量化条目见 [简历条目与项目自述](docs/13-简历条目与项目自述.md)
- Gate 2 遗留：demo 地址与 3 分钟演示视频仍为 ⏳，未在发布说明中虚报

## 快速启动

### 1. 环境要求

- JDK 17
- Maven 3.9+
- Docker Desktop（Redis / RocketMQ）
- MySQL 8 本机实例（默认 3306）

> 本机默认 `java` 可能是 24，编译/运行前需把 `JAVA_HOME` 指向 JDK 17（本机路径 `C:\Users\huang\.jdks\openjdk-17.0.2`）。

### 2. 启动中间件

```bash
docker compose up -d redis rocketmq-namesrv rocketmq-broker
```

RocketMQ 已接入 30min 延迟消息做超时取消；`OrderTimeoutScanner` 扫表兜底，broker 不可用时下单不受影响。

### 3. 初始化数据库

```bash
mysql -u root -p --default-character-set=utf8mb4 < db/schema.sql
mysql -u root -p --default-character-set=utf8mb4 < db/seed.sql
mysql -u root -p --default-character-set=utf8mb4 < db/seed_catalog.sql
```

`seed.sql` 建测试账号，`seed_catalog.sql` 造 5 科室 / 20 医生 / 30 天排班，均可重复执行。

### 4. 启动应用

IDEA 里运行 `com.hospital.HospitalApplication`，或：

```bash
mvn -pl hospital-launch -am spring-boot:run
```

数据库密码通过 `application.yml` 的 `${DB_PASSWORD:...}` 读取，可用环境变量覆盖。

### 5. 验证

```bash
curl http://localhost:8080/api/v1/ping
curl http://localhost:8080/api/v1/departments
curl http://localhost:8080/v3/api-docs
```

- OpenAPI JSON 返回全部接口定义；Swagger UI：<http://localhost:8080/swagger-ui.html>；
- 数据库初始化按 `schema.sql → seed.sql → seed_catalog.sql` 顺序执行；演示/压测环境另有 `seed_demo.sql`、`seed_jmeter_users.sql` 可按需使用。

### 6. 监控（Prometheus + Grafana）

```bash
docker compose up -d prometheus grafana
curl http://localhost:8080/actuator/prometheus
```

- Prometheus：<http://localhost:9090>
- Grafana：<http://localhost:3000>（admin/admin），Dashboard「医院挂号平台-核心指标」自动加载（QPS / RT / 库存 / 错误率）
- 指标口径与 PromQL 见 [可观测性文档](docs/05-可观测性.md)，截图见 `docs/img/grafana-dashboard.png`

### 7. 单元测试与质量门禁

```bash
mvn test              # 单元测试：JUnit 5 + Mockito，不需要 Docker
mvn verify            # 单元测试 + Testcontainers 集成测试（MySQL 8 + Redis 7）+ 阿里 P3C
mvn -DskipITs verify  # 没起 Docker 时：单元测试 + P3C 静态检查
# 单个模块 / 单个测试类
mvn -pl hospital-api -Dtest=OrderServiceTest test
```

- 单测使用 JUnit 5 + Mockito，不依赖 MySQL / Redis / RocketMQ / Docker；
- 集成测试 `RegistrationFlowIT` 用 Testcontainers 2.0.5 启动隔离的 MySQL 8.0 + Redis 7，覆盖放号预热 → prepare → 下单（含幂等重放）→ 支付 → 退号回补；测试中关闭 RocketMQ / Sentinel / 对账 Job。需要 Docker Desktop，详见 [集成测试与静态检查](docs/12-集成测试与静态检查.md)；
- 静态检查：`maven-pmd-plugin 3.21.0` + 阿里 P3C 2.1.1，规则集 `config/pmd/p3c-ruleset.xml`，首轮基线 35 条已清零；`mvn verify` 在 `verify` 阶段执行 `pmd:check`（默认不扫描测试代码）；
- JaCoCo 报告位于各模块 `target/site/jacoco/index.html`（`jacoco.csv` 可用于统计）；
- 当前共 85 个单元测试 + 1 个集成测试：核心链路服务类（Prepare / Order / Payment / Cancel / OrderExpireHandler / RegistrationStateService / RegistrationLimitService / RegistrationQueryService）以及 SentinelGuard 降级、支付 Redis 故障降级、我的预约分页等测试；核心 7 服务行覆盖率 98.6%、分支 90.7%；hospital-domain 行覆盖率 98.3%。

### 8. 压测（JMeter）

- 数据准备 / 清理 SQL：`db/seed_jmeter_users.sql`（1000 账号 + 10 个 100 号专用号源）、`db/cleanup_jmeter_data.sql`；
- 脚本：`jmeter/hospital-load-test.jmx`，参数文件：`jmeter/data/users.csv`（1000 行，无表头：`phone,password,scheduleId`）；
- 完整步骤、造数预热、结果核对与 12/21 实测数据见 [压测手册](docs/06-压测手册.md)；12/22 优化前基线与瓶颈定位见 [压测报告](docs/07-压测报告.md)；
- 批量采集单档基线：`PROFILE=0 bash jmeter/scripts/run-baseline-tier.sh L3 1000 1 10`（脚本自动复位/预热/压测/采集，慢 SQL 诊断见 `db/diag_slow_query.sql`）；
- 快速运行（先启动应用并预热号源 `9001~9010`）：

```bash
jmeter -n -t jmeter/hospital-load-test.jmx \
  -l jmeter/result/run.jtl -e -o jmeter/result/html-report \
  -Jthreads=1000 -JrampUp=10 -Jloops=1 \
  -JuserFile=$PWD/jmeter/data/users.csv
```

> 压测口径建议临时关闭 Sentinel：启动参数加 `--hospital.sentinel.enabled=false`；`jmeter/result/` 为本地运行产物，已 gitignore。

### 9. 生产/演示部署（Docker Compose + Nginx）

- 生产编排：`docker-compose.prod.yml`（mysql / redis / rocketmq-namesrv / rocketmq-broker / app / nginx），
  环境变量模板 `.env.example`，Nginx 配置 `docker/nginx/default.conf`，app 镜像 `deploy/Dockerfile`；
- 前端源码在 `frontend/`，构建产物 `frontend/dist/` 由 Nginx 挂载；本地构建：

```bash
mvn -q -DskipTests package
cp hospital-launch/target/hospital-registration.jar deploy/app.jar
cd frontend && npm ci && npm run build && cd ..
cp .env.example .env   # 修改 MYSQL_ROOT_PASSWORD / JWT_SECRET / HTTP_PORT
docker compose -f docker-compose.prod.yml --env-file .env up -d mysql redis rocketmq-namesrv rocketmq-broker
docker compose -f docker-compose.prod.yml --env-file .env up -d --build app nginx
```

- 完整部署步骤、放号预热命令、2C4G 资源与安全说明、验证记录见 [部署与前端说明](docs/10-部署与前端.md)。

## 测试账号

| 手机号 | 密码（客户端传 MD5） | 角色 |
|---|---|---|
| 13800138000 | `e10adc3949ba59abbe56e057f20f883e`（即 123456） | PATIENT |
| 13900139000 | 同上 | ADMIN |

> 密码为 demo 约定：客户端传 MD5，服务端只比对。生产应改为 HTTPS 明文 + BCrypt 存储。

## 目录结构

```
.
├── db/                 建表与造数脚本
├── docs/               需求、用例、库表、复盘、规划
├── hospital-common/    公共基础
├── hospital-domain/    领域模型
├── hospital-api/       患者端接口
├── hospital-admin/     管理端接口（放号 / 爽约 / 对账）
├── hospital-launch/    启动与配置（含 Testcontainers 集成测试）
├── frontend/           Vue3 + Element Plus 前端（号源列表 / 抢号 / 我的预约）
├── config/             P3C 规则集等静态检查配置
├── deploy/             app 的 Dockerfile 与构建产物目录（app.jar 不入库）
├── jmeter/             JMeter 压测脚本、1000 用户参数化数据
├── docker/             Nginx / RocketMQ / Prometheus / Grafana 配置
├── docker-compose.yml  本机开发：Redis / RocketMQ / Prometheus / Grafana
└── docker-compose.prod.yml  生产/演示：MySQL / Redis / RocketMQ / app / Nginx
```

## 文档

- [需求边界](docs/01-需求边界.md)
- [用例与主流程](docs/02-用例.md)
- [数据库设计](docs/03-数据库设计.md)
- [可观测性](docs/05-可观测性.md)
- [压测手册](docs/06-压测手册.md)
- [压测报告](docs/07-压测报告.md)
- [压测前后对比报告](docs/08-压测前后对比报告.md)
- [故障演练报告](docs/09-故障演练报告.md)
- [部署与前端说明](docs/10-部署与前端.md)
- [架构与演示说明](docs/11-架构与演示说明.md)
- [集成测试与静态检查](docs/12-集成测试与静态检查.md)
- [简历条目与项目自述](docs/13-简历条目与项目自述.md)
- [v1.0 发布说明](docs/14-v1.0发布说明.md)
- [接口文档](docs/plan/医院挂号平台-接口文档.md)
- [每日任务规划](docs/plan/医院挂号平台-每日任务规划.md)

## Roadmap

| 日期 | 内容 |
|---|---|
| 12/07 | Redis Key 设计、Lua 预扣/回补、库存预热 |
| 12/08 | `POST /registrations/prepare` 抢号凭证 |
| 12/09 | `POST /registrations` 下单 + MQ 延迟消息 |
| 12/10 | 幂等 + 100 并发零超卖单测 |
| 12/11 | 超时自动取消、库存回补 |
| 12/12 | 模拟支付 + 就诊序号分配 |
| 12/13 | 全链路压测（Gate：100 并发抢 30 号） |
| 12/14–12/20 | 退号、候补、限购、限流、监控、对账 |
| 12/21–12/27 | 压测优化、部署、前端 3 页面、演示 |
| 12/28–12/31 | README 定稿、集成测试、tag v1.0 |

## 设计要点（持续补充）

- **防超卖**：Redis Lua 原子预扣，不用分布式锁；DB 唯一索引兜底。
- **幂等**：下单 `idempotentKey` + 唯一索引；支付/取消靠状态机。
- **一致**：Redis 是快照，`doctor_schedule.available_slots` 是对账基准。
- **鉴权**：JWT 无状态；登出用 Redis 黑名单（TTL = token 剩余有效期）。
- **可观测**：TraceId 贯穿请求、日志、响应。
- **最终一致**：库存对账 Job 以 `DB = total - 有效单数` 为基准检测 Redis 差异，两轮确认后自动修复并写 `reconcile_record` 审计/告警。
