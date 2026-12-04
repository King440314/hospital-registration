package com.hospital.api.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.api.user.dto.RealNameRequest;
import com.hospital.api.user.dto.UserProfileResponse;
import com.hospital.api.user.entity.PatientProfile;
import com.hospital.api.user.entity.SysUser;
import com.hospital.api.user.mapper.PatientProfileMapper;
import com.hospital.api.user.mapper.SysUserMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import com.hospital.common.util.IdCardUtil;
import com.hospital.common.util.MaskUtil;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final PatientProfileMapper profileMapper;

    public UserService(SysUserMapper userMapper, PatientProfileMapper profileMapper) {
        this.userMapper = userMapper;
        this.profileMapper = profileMapper;
    }

    public UserProfileResponse me(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "用户不存在");
        }
        PatientProfile profile = profileMapper.selectOne(Wrappers.<PatientProfile>lambdaQuery()
                .eq(PatientProfile::getUserId, userId));
        boolean verified = Integer.valueOf(1).equals(user.getRealNameVerified());
        String realName = verified && profile != null ? MaskUtil.name(profile.getRealName()) : null;
        String idCard = verified && profile != null ? MaskUtil.idCard(profile.getIdCard()) : null;
        return new UserProfileResponse(user.getId(), MaskUtil.phone(user.getPhone()),
                realName, idCard, verified, user.getCreditScore(), user.getNoShowCount());
    }

    @Transactional(rollbackFor = Exception.class)
    public void realName(Long userId, RealNameRequest request) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "用户不存在");
        }

        String idCard = request.getIdCard().trim().toUpperCase(Locale.ROOT);
        if (!IdCardUtil.isValid(idCard)) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "身份证号不合法");
        }

        PatientProfile current = profileMapper.selectOne(Wrappers.<PatientProfile>lambdaQuery()
                .eq(PatientProfile::getUserId, userId));
        if (current != null) {
            if (current.getIdCard().equalsIgnoreCase(idCard)) {
                return; // 幂等：重复提交同一身份证
            }
            throw BizException.of(ErrorCode.ILLEGAL_STATE, "已完成实名认证，不可修改");
        }

        PatientProfile sameCard = profileMapper.selectOne(Wrappers.<PatientProfile>lambdaQuery()
                .eq(PatientProfile::getIdCard, idCard));
        if (sameCard != null) {
            throw BizException.of(ErrorCode.ID_CARD_CONFLICT);
        }

        PatientProfile profile = new PatientProfile();
        profile.setUserId(userId);
        profile.setRealName(request.getRealName().trim());
        profile.setIdCard(idCard);
        try {
            profileMapper.insert(profile);
        } catch (DuplicateKeyException ex) {
            // 并发下唯一索引兜底
            throw BizException.of(ErrorCode.ID_CARD_CONFLICT);
        }

        SysUser update = new SysUser();
        update.setId(userId);
        update.setRealNameVerified(1);
        userMapper.updateById(update);
    }
}
