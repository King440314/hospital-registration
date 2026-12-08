package com.hospital.api.registration.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

/**
 * 黑名单判定。只看"此刻生效"的记录：
 * {@code status = 1 AND expire_time > now}。
 * <p>
 * 表里不建唯一索引：同一用户可以有多次拉黑历史（爽约 → 解除 → 再爽约），
 * 12/16 的自动判定直接插一行新记录即可。
 */
@Mapper
public interface BlacklistMapper {

    @Select("""
            SELECT COUNT(*) FROM blacklist
            WHERE user_id = #{userId} AND status = 1 AND expire_time > #{now}
            """)
    int countActive(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
