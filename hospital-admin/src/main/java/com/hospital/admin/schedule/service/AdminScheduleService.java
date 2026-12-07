package com.hospital.admin.schedule.service;

import com.hospital.admin.schedule.dto.OpenResultVO;
import com.hospital.admin.schedule.mapper.AdminScheduleMapper;
import com.hospital.admin.schedule.model.ScheduleRow;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import com.hospital.common.web.UserContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * 放号：DRAFT → OPEN，并把 DB 余量预热成 Redis 快照。
 * <p>
 * 幂等设计：
 * <ul>
 *   <li>状态是 DRAFT 才走 UPDATE，且带 {@code version} 乐观锁——并发点两次只有一次成功；</li>
 *   <li>已经是 OPEN 的号源重复调用，直接刷新快照并返回当前余量，不报错。</li>
 * </ul>
 * 为什么预热用 {@code available_slots} 而不是 {@code total_slots}：
 * 重放时可能已有挂号单，用量会把号多放出去。
 * <p>
 * 已知窗口：Redis 写入成功、事务提交失败时，DB 仍是 DRAFT 而 Redis 已有快照。
 * 由于预热是覆盖写同一值且凭 DB 余量，重试一次即自愈；对账 Job（12/19）也会兜住。
 */
@Service
public class AdminScheduleService {

    private static final Logger log = LoggerFactory.getLogger(AdminScheduleService.class);

    private static final String ROLE_ADMIN = "ADMIN";
    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_OPEN = "OPEN";

    private final AdminScheduleMapper scheduleMapper;
    private final SlotStockRepository stockRepository;

    public AdminScheduleService(AdminScheduleMapper scheduleMapper, SlotStockRepository stockRepository) {
        this.scheduleMapper = scheduleMapper;
        this.stockRepository = stockRepository;
    }

    @Transactional(rollbackFor = Exception.class)
    public OpenResultVO open(Long scheduleId) {
        requireAdmin();
        if (scheduleId == null || scheduleId <= 0) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "号源 ID 不合法");
        }

        ScheduleRow row = scheduleMapper.selectRow(scheduleId);
        if (row == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "号源不存在");
        }
        if (row.getWorkDate() == null) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "号源缺少就诊日期，无法计算预热截止时间");
        }

        int stock = row.getAvailableSlots() == null ? 0 : row.getAvailableSlots();
        if (stock <= 0) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE,
                    "该号源没有可放余量（available_slots=" + stock + "），请先加号再放号");
        }

        String status = row.getStatus();
        if (STATUS_DRAFT.equals(status)) {
            int updated = scheduleMapper.openByIdAndVersion(scheduleId,
                    row.getVersion() == null ? 0 : row.getVersion());
            if (updated == 0) {
                throw BizException.of(ErrorCode.ILLEGAL_STATE, "放号冲突：状态或版本已变化，请刷新后重试");
            }
            status = STATUS_OPEN;
        } else if (!STATUS_OPEN.equals(status)) {
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "当前状态不允许放号：" + status);
        }

        Instant deadline = SlotStockRepository.deadlineOf(row.getWorkDate());
        boolean written = stockRepository.preheat(scheduleId, stock, deadline, true);

        log.info("放号完成 scheduleId={} stockInRedis={} deadline={} written={} operator={}",
                scheduleId, stock, deadline, written, UserContext.userId());
        return new OpenResultVO(scheduleId, status, stock, written);
    }

    private void requireAdmin() {
        if (!ROLE_ADMIN.equals(UserContext.role())) {
            throw BizException.of(ErrorCode.FORBIDDEN, "仅管理员可执行放号操作");
        }
    }
}
