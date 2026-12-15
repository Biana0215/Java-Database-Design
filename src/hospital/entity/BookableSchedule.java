package hospital.entity;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 预约下拉框只需排班、科室及医生公开信息。 */
public record BookableSchedule(int scheduleId, int deptId, String deptName, int doctorId,
                               String doctorName, String title, LocalDate date, String period, BigDecimal fee) {}
