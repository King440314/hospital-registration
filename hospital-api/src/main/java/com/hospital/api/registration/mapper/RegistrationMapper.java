package com.hospital.api.registration.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.api.registration.entity.Registration;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 挂号单的读写。准入计数 + 下单落库都在这里。
 * <p>
 * 计数全部直接吃 {@code registration} 的冗余字段（doctor_id / department_id / work_date），
 * 不 join {@code doctor_schedule}——这正是 12/02 决定冗余的原因：
 * 准入校验是高频读，join 三张表不划算。
 * <p>
 * 计数口径固定为 {@code active_flag = 1}：取消 / 过期 / 停诊都会把 active_flag 置 NULL，
 * 所以历史单天然不计入限购与重复挂号。
 */
@Mapper
public interface RegistrationMapper extends BaseMapper<Registration> {

    /** 幂等键查单：命中说明是重复提交，直接返回原单 */
    @Select("""
            SELECT * FROM registration WHERE idempotent_key = #{idempotentKey} LIMIT 1
            """)
    Registration selectByIdempotentKey(@Param("idempotentKey") String idempotentKey);

    /** 按单号查单：幂等缓存（Redis idem:）只存 orderNo，命中后要回库取完整单据 */
    @Select("""
            SELECT * FROM registration WHERE order_no = #{orderNo} LIMIT 1
            """)
    Registration selectByOrderNo(@Param("orderNo") String orderNo);

    /** 超时扫描兜底：捞一批"仍是待支付、但已过支付截止时间"的单号 */
    @Select("""
            SELECT order_no FROM registration
            WHERE status = 'PENDING_PAY' AND expire_time < NOW()
            ORDER BY expire_time
            LIMIT #{limit}
            """)
    List<String> selectExpiredPendingOrderNos(@Param("limit") int limit);

    /**
     * 支付第一步：抢占状态（PENDING_PAY → PAID）并写支付时间。
     * <p>
     * 分两步而不是一条 SQL，是为了让"就诊序号"只在抢到状态后才分配：
     * 并发支付时，抢输的请求在这里就返回 0，不会白拿一个号，序号不会出现空洞。
     * 两步在同一个事务里，中间状态对外不可见。
     *
     * @return 1 抢到；0 状态已不是 PENDING_PAY（并发支付/已取消/已过期）
     */
    @Update("""
            UPDATE registration
            SET status = 'PAID', pay_time = #{payTime}
            WHERE id = #{id} AND status = 'PENDING_PAY'
            """)
    int markPaid(@Param("id") Long id, @Param("payTime") LocalDateTime payTime);

    /** 支付第二步：写就诊序号（同一事务内，紧随 markPaid） */
    @Update("""
            UPDATE registration SET queue_no = #{queueNo} WHERE id = #{id}
            """)
    int updateQueueNo(@Param("id") Long id, @Param("queueNo") Integer queueNo);

    /**
     * 带状态守卫的状态流转，即"状态机的并发版本"。
     * <p>
     * 同一张单被并发支付/取消时，只有第一个能成功；第二个影响行数为 0，
     * 调用方按"已被处理"做幂等返回，而不是报错。
     * <p>
     * 终止态（CANCELLED / EXPIRED / REFUNDED）顺手把 active_flag 置 NULL，
     * 这样 uk_user_schedule 自动放行，用户之后能重新挂号，不用再补一条 UPDATE。
     *
     * @return 1 流转成功；0 状态已不是 from（被别人改过或本来就不同）
     */
    @Update("""
            UPDATE registration
            SET status = #{to},
                update_time = NOW(),
                cancel_time = CASE WHEN #{to} IN ('CANCELLED', 'REFUNDED') THEN NOW() ELSE cancel_time END,
                active_flag = CASE WHEN #{to} IN ('CANCELLED', 'EXPIRED', 'REFUNDED', 'NO_SHOW') THEN NULL ELSE active_flag END
            WHERE id = #{id} AND status = #{from}
            """)
    int transitStatus(@Param("id") Long id, @Param("from") String from, @Param("to") String to);

    /**
     * 取消 / 退号专用流转：带状态守卫，终止态释放唯一索引，同时写 cancel_time / cancel_reason。
     * <p>
     * 单独一条 SQL 而不是扩展 transitStatus：expire 路径不该写取消原因，
     * 两条路径各自表达清楚，调用方不容易漏参数。
     *
     * @return 1 本次流转生效；0 状态已不是 from（并发重复取消 / 已被支付或超时处理）
     */
    @Update("""
            UPDATE registration
            SET status = #{to},
                update_time = NOW(),
                cancel_time = NOW(),
                cancel_reason = #{reason},
                active_flag = NULL
            WHERE id = #{id} AND status = #{from}
            """)
    int cancelTransit(@Param("id") Long id, @Param("from") String from, @Param("to") String to,
                      @Param("reason") String reason);

    /**
     * DB 侧余量 -1。<b>相对更新</b>（{@code available_slots - 1}）本身是原子的，
     * 不需要 version 也不需要重试；条件 {@code available_slots > 0} 防止扣成负数。
     * <p>
     * version 留给对账回写绝对值（"以 DB 为准 SET 成某个数"）的场景。
     *
     * @return 1 成功；0 说明已经没号了
     */
    @Update("""
            UPDATE doctor_schedule
            SET available_slots = available_slots - 1
            WHERE id = #{scheduleId} AND available_slots > 0
            """)
    int decreaseAvailable(@Param("scheduleId") Long scheduleId);

    /** 同一号源是否已有有效单（重复挂号） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND schedule_id = #{scheduleId} AND active_flag = 1
            """)
    int countActiveBySchedule(@Param("userId") Long userId, @Param("scheduleId") Long scheduleId);

    /** 同一用户同一天的有效单数（当日总限购） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND active_flag = 1 AND work_date = #{workDate}
            """)
    int countActiveByDate(@Param("userId") Long userId, @Param("workDate") LocalDate workDate);

    /** 同一用户同一天同一医生的有效单数（同医生限购） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND active_flag = 1
              AND work_date = #{workDate} AND doctor_id = #{doctorId}
            """)
    int countActiveByDoctor(@Param("userId") Long userId,
                            @Param("doctorId") Long doctorId,
                            @Param("workDate") LocalDate workDate);

    /** 同一用户同一天同一科室的有效单数（同科室限购） */
    @Select("""
            SELECT COUNT(*) FROM registration
            WHERE user_id = #{userId} AND active_flag = 1
              AND work_date = #{workDate} AND department_id = #{departmentId}
            """)
    int countActiveByDepartment(@Param("userId") Long userId,
                                @Param("departmentId") Long departmentId,
                                @Param("workDate") LocalDate workDate);
}
