package com.hospital.api.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.api.user.entity.PatientProfile;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface PatientProfileMapper extends BaseMapper<PatientProfile> {

    /** 下单时查就诊人档案；独立方法便于单元测试，不依赖 MyBatis-Plus Lambda Wrapper 元数据 */
    @Select("SELECT * FROM patient_profile WHERE user_id = #{userId} LIMIT 1")
    PatientProfile selectByUserId(@Param("userId") Long userId);
}
