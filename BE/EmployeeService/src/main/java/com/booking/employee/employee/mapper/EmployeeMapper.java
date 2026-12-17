package com.booking.employee.employee.mapper;

import com.booking.employee.employee.dto.EmployeeResponse;
import com.booking.employee.employee.entity.Employee;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface EmployeeMapper {
    EmployeeResponse toResponse(Employee employee);
}
