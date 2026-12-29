package com.hospital.api.catalog.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hospital.api.catalog.dto.ScheduleQuery;
import com.hospital.api.catalog.dto.ScheduleVO;
import com.hospital.api.catalog.dto.StockVO;
import com.hospital.api.catalog.mapper.DoctorMapper;
import com.hospital.api.catalog.mapper.DoctorScheduleMapper;
import com.hospital.common.api.PageResult;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.stock.SlotStockRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class ScheduleService {

    private static final int MAX_RANGE_DAYS = 14;
    private static final int MAX_PAGE_SIZE = 100;

    private final DoctorScheduleMapper scheduleMapper;
    private final DoctorMapper doctorMapper;
    private final SlotStockRepository stockRepository;

    public ScheduleService(DoctorScheduleMapper scheduleMapper, DoctorMapper doctorMapper,
                           SlotStockRepository stockRepository) {
        this.scheduleMapper = scheduleMapper;
        this.doctorMapper = doctorMapper;
        this.stockRepository = stockRepository;
    }

    public List<ScheduleVO> listByDoctor(Long doctorId, LocalDate startDate, LocalDate endDate) {
        if (doctorId == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "医生 ID 不能为空");
        }
        if (startDate == null || endDate == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "startDate 和 endDate 不能为空");
        }
        if (endDate.isBefore(startDate)) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "endDate 不能早于 startDate");
        }
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "查询跨度不能超过 14 天");
        }
        if (doctorMapper.selectById(doctorId) == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "医生不存在");
        }
        return scheduleMapper.selectByDoctorAndRange(doctorId, startDate, endDate);
    }

    public PageResult<ScheduleVO> page(ScheduleQuery query) {
        if (query.getPageNum() < 1) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "pageNum 必须大于 0");
        }
        if (query.getPageSize() < 1 || query.getPageSize() > MAX_PAGE_SIZE) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "pageSize 必须在 1~" + MAX_PAGE_SIZE + " 之间");
        }
        if (query.getOnlyAvailable() == null) {
            query.setOnlyAvailable(Boolean.TRUE);
        }
        Page<ScheduleVO> page = new Page<>(query.getPageNum(), query.getPageSize());
        IPage<ScheduleVO> result = scheduleMapper.selectSchedulePage(page, query);
        return PageResult.of(result.getCurrent(), result.getSize(), result.getTotal(), result.getRecords());
    }

    public ScheduleVO detail(Long id) {
        ScheduleVO schedule = scheduleMapper.selectDetail(id);
        if (schedule == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "号源不存在");
        }
        return schedule;
    }

    /**
     * 查余量：DB 余量 + Redis 快照 + 两者差值。
     * <p>
     * Redis 未预热时 {@code preheated=false}、{@code redisAvailable=null}、{@code diff=null}，
     * 不返回 0——0 的语义是"售罄"，混用会让排查方向跑偏。
     */
    public StockVO stock(Long id) {
        ScheduleVO schedule = detail(id);
        Integer redisAvailable = stockRepository.remaining(id);
        Integer dbAvailable = schedule.getAvailableSlots();

        StockVO vo = new StockVO();
        vo.setScheduleId(id);
        vo.setWorkDate(schedule.getWorkDate());
        vo.setStatus(schedule.getStatus());
        vo.setTotalSlots(schedule.getTotalSlots());
        vo.setDbAvailable(dbAvailable);
        vo.setRedisAvailable(redisAvailable);
        vo.setPreheated(redisAvailable != null);
        vo.setDiff(redisAvailable == null || dbAvailable == null ? null : dbAvailable - redisAvailable);
        // 契约字段（接口文档 4.3）：availableSlots 优先 Redis，未预热回退 DB；cacheHit 标记本次来源
        vo.setAvailableSlots(redisAvailable != null ? redisAvailable : dbAvailable);
        vo.setServerTime(LocalDateTime.now());
        vo.setCacheHit(redisAvailable != null);
        return vo;
    }
}
