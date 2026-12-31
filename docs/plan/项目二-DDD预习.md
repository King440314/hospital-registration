# 项目二 · DDD 预习笔记（2026-12-31）

> 目的：在项目一 `v1.0` 封版后，为项目二（DDD / COLA 方向）做概念预习，不重构项目一、不提前写业务代码。
> 原则：先用项目一的业务场景理解概念，再在新项目中落地。

---

## 1. 为什么项目二要做 DDD

项目一采用技术分层（controller / service / mapper），把核心链路做稳了，但业务边界主要靠包名区分：

- `Registration` 的创建、支付、取消、候补履约分布在多个 Service 中，状态流转规则与业务动作分离；
- `Slot`（号源）、`Reservation`（挂号单）、`Waitlist`（候补）、`Patient`（用户/实名）之间的边界只是目录约定，没有显式上下文边界；
- 与外部系统（HIS mock、支付 mock）的交互靠直接调用，缺少防腐层（ACL）抽象。

项目二想练习：

1. 用 **限界上下文** 划清业务边界；
2. 用 **聚合 + 聚合根 + 领域事件** 表达业务不变量和状态变化；
3. 用 **COLA / DDD 分层** 把领域模型与技术实现解耦；
4. 用 **ACL** 隔离外部系统（对应项目一的 HIS / 支付 mock）。

---

## 2. 战略设计（先划边界）

- **子域**：核心域（预约挂号）、支撑域（号源排班、候补通知）、通用域（用户/认证、支付）；
- **限界上下文（Bounded Context）**：每个上下文有独立的模型、术语和数据所有权；
- **通用语言（Ubiquitous Language）**：同一上下文内统一叫法，例如“号源”“挂号单”“预约”“退号”“爽约”；
- **上下文映射（Context Map）**：上下游关系、共享内核、防腐层、开放主机服务、事件驱动集成。

结合项目一的候选上下文：

| 上下文 | 职责 | 与其他上下文的关系 |
|---|---|---|
| 号源排班 | 排班、放号、号源余量 | 为预约挂号提供可预约号源（上游） |
| 预约挂号 | prepare、下单、支付后确认、取消/退号、爽约 | 预约核心域；依赖号源上下文 |
| 用户与实名 | 注册、登录、实名档案、黑名单/信用分 | 通用域；为预约提供身份与资格 |
| 支付 | 模拟支付、退款 | 通用域；与预约挂号通过事件/ACL 解耦 |
| 候补通知 | 候补队列、捡漏通知 | 监听预约释放事件，异步通知 |

> 练习：画一张上下文映射图，标出上下游方向、集成方式（同步 API / 领域事件 / ACL）。

---

## 3. 战术设计（再落模型）

- **实体（Entity）**：有唯一标识、生命周期和状态；如挂号单 `Reservation`；
- **值对象（Value Object）**：无唯一标识、不可变；如金额 `Money`、号源 ID、就诊日期时段；
- **聚合（Aggregate） / 聚合根（Aggregate Root）**：一致性边界；外部只能通过聚合根修改聚合内对象；
- **仓储（Repository）**：按聚合根存取，返回领域对象而不是裸表；
- **领域服务（Domain Service）**：跨聚合、无天然归属的业务逻辑；
- **领域事件（Domain Event）**：已经发生的业务事实，如 `ReservationPaid`、`ReservationCancelled`、`StockReleased`；
- **工厂（Factory）**：复杂聚合的创建逻辑。

结合项目一的候选聚合：

- `Reservation` 聚合：状态机、幂等键、金额、就诊序号；方法如 `pay()`、`cancel()`、`markNoShow()`；
- `Slot` / 号源聚合：总号数、可预约数、放号状态、版本；
- `Waitlist` 聚合：候补状态、通知窗口、排队位置；
- 领域事件：`ReservationPaid`、`ReservationCancelled`、`SlotStockReleased`、`WaitlistNotified`。

---

## 4. DDD + COLA 分层

```text
adapter（输入/输出适配）
  ├── web / controller / dto
  ├── rpc / mq / 外部系统 ACL
app（应用层：编排用例，不写核心规则）
  ├── command / query（CQRS 可选）
  └── 事务、幂等、调用领域模型
domain（领域层：核心业务规则）
  ├── model / aggregate / entity / value object
  ├── domain service / domain event
  └── repository 接口（不依赖基础设施）
infrastructure（基础设施层）
  ├── repository 实现 / mapper / dao
  ├── cache / mq / 外部系统实现
  └── 技术组件
```

- 领域层不依赖 Spring / MyBatis / Redis / RocketMQ；
- 应用层负责用例编排、事务边界和幂等；
- 防腐层（ACL）隔离外部系统（项目一的 HIS mock、支付 mock 可对应 ACL 适配器）；
- 可选：CQRS（读写分离）、事件驱动（领域事件 + MQ）。

---

## 5. 用项目一业务做小练习

1. **画上下文映射图**：按第 2 节的 5 个上下文，标出同步调用 / 领域事件 / ACL；
2. **画预约挂号聚合边界**：明确 `Reservation` 聚合根、内部值对象、跨聚合引用（只引用 ID），以及哪些操作必须在同一事务内；
3. **写一条核心用例的事件流**：
   ```text
   prepare → ReservationCreated → StockHeld → ReservationPaid → SlotStockDecremented
   ReservationCancelled → SlotStockReleased → WaitlistNotified
   ```
4. **列 3 个项目一「DDD 能改善」的问题**（示例方向）：
   - `Registration` 状态流转规则分散在多个 Service，可收敛进 `Reservation` 聚合；
   - `slot` 余量扣减与挂号单创建跨聚合，需明确一致性边界与领域事件；
   - HIS / 支付 mock 与业务代码耦合，可抽 ACL 适配器。

> 产出：一页 `项目二-DDD上下文与聚合草图`（建议用 Mermaid 或 draw.io，后续放到项目二仓库）。

---

## 6. 推荐资料与学习顺序

1. Eric Evans《领域驱动设计》——重点读战略设计、通用语言、限界上下文、聚合；
2. Vaughn Vernon《实现领域驱动设计》——聚合设计规则、领域事件、仓储；
3. 阿里 COLA 官方文档与开源示例——了解 adapter / app / domain / infrastructure 分层和 CQRS 扩展；
4. 结合项目一回看：`docs/02-用例.md`、`docs/04-号源模型与库存口径.md`、`docs/11-架构与演示说明.md`。

---

## 7. 完成标准与后续

- [ ] 完成一页上下文映射图与一页聚合草图；
- [ ] 列出 3 个 DDD 可改善的问题及对应重构思路；
- [ ] 确定项目二的仓库结构与模块拆分（adapter / app / domain / infrastructure）；
- [ ] 1/18 项目一正式封版后，启动项目二第一个用例（建议：预约挂号核心链路）。

> 今天只做预习，不修改项目一代码；项目一在 1/05–1/15 期间冻结，只修线上 demo 的严重 bug。
