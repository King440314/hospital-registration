package com.hospital.api.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.api.user.entity.SysUser;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 锁用户行，用于串行化同一用户的并发下单（限购复检）与爽约计数。
     * 必须在事务内调用，事务提交/回滚后释放行锁。
     */
    @Select("SELECT id FROM sys_user WHERE id = #{userId} FOR UPDATE")
    Long lockById(@Param("userId") Long userId);
}
