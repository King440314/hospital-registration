package com.hospital.api.catalog.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.hospital.api.catalog.dto.DepartmentVO;
import com.hospital.api.catalog.dto.DoctorVO;
import com.hospital.api.catalog.entity.Department;
import com.hospital.api.catalog.entity.Doctor;
import com.hospital.api.catalog.mapper.DepartmentMapper;
import com.hospital.api.catalog.mapper.DoctorMapper;
import com.hospital.common.exception.BizException;
import com.hospital.common.exception.ErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CatalogService {

    private final DepartmentMapper departmentMapper;
    private final DoctorMapper doctorMapper;

    public CatalogService(DepartmentMapper departmentMapper, DoctorMapper doctorMapper) {
        this.departmentMapper = departmentMapper;
        this.doctorMapper = doctorMapper;
    }

    public List<DepartmentVO> listDepartments() {
        List<Department> departments = departmentMapper.selectList(Wrappers.<Department>lambdaQuery()
                .eq(Department::getStatus, 1)
                .orderByAsc(Department::getSort)
                .orderByAsc(Department::getId));
        return departments.stream()
                .map(d -> new DepartmentVO(d.getId(), d.getName(), d.getParentId(), d.getSort()))
                .toList();
    }

    public List<DoctorVO> listDoctors(Long departmentId) {
        if (departmentId == null) {
            throw BizException.of(ErrorCode.PARAM_INVALID, "科室 ID 不能为空");
        }
        List<Doctor> doctors = doctorMapper.selectList(Wrappers.<Doctor>lambdaQuery()
                .eq(Doctor::getDepartmentId, departmentId)
                .eq(Doctor::getStatus, 1)
                .orderByAsc(Doctor::getId));
        return doctors.stream()
                .map(d -> new DoctorVO(d.getId(), d.getName(), d.getTitle(), d.getDepartmentId(),
                        d.getAvatar(), d.getGoodAt()))
                .toList();
    }
}
