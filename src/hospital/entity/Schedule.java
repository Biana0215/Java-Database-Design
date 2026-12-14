package hospital.entity;

import java.time.LocalDate;

/**
 * 排班实体，对应 schedule 表。
 * doctorName、deptName、doctorTitle、availableCount、bookedCount、stoppedCount 为非表字段，
 * 仅用于查询联表/聚合回填，不参与 INSERT/UPDATE。
 */
public class Schedule {

    private int scheduleId;
    private int doctorId;
    private int deptId;
    private LocalDate workDate;
    private String period;
    private int slotTotal;
    private String status;

    private String doctorName;
    private String doctorTitle;
    private String deptName;
    private Integer availableCount;
    private Integer bookedCount;
    private Integer stoppedCount;

    public Schedule() {
    }

    public Schedule(int scheduleId, int doctorId, LocalDate workDate, String period,
                    int slotTotal, String status) {
        this.scheduleId = scheduleId;
        this.doctorId = doctorId;
        this.workDate = workDate;
        this.period = period;
        this.slotTotal = slotTotal;
        this.status = status;
    }

    public int getScheduleId() { return scheduleId; }
    public void setScheduleId(int scheduleId) { this.scheduleId = scheduleId; }

    public int getDoctorId() { return doctorId; }
    public void setDoctorId(int doctorId) { this.doctorId = doctorId; }

    public int getDeptId() { return deptId; }
    public void setDeptId(int deptId) { this.deptId = deptId; }

    public LocalDate getWorkDate() { return workDate; }
    public void setWorkDate(LocalDate workDate) { this.workDate = workDate; }

    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }

    public int getSlotTotal() { return slotTotal; }
    public void setSlotTotal(int slotTotal) { this.slotTotal = slotTotal; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getDoctorName() { return doctorName; }
    public void setDoctorName(String doctorName) { this.doctorName = doctorName; }

    public String getDoctorTitle() { return doctorTitle; }
    public void setDoctorTitle(String doctorTitle) { this.doctorTitle = doctorTitle; }

    public String getDeptName() { return deptName; }
    public void setDeptName(String deptName) { this.deptName = deptName; }

    public Integer getAvailableCount() { return availableCount; }
    public void setAvailableCount(Integer availableCount) { this.availableCount = availableCount; }

    public Integer getBookedCount() { return bookedCount; }
    public void setBookedCount(Integer bookedCount) { this.bookedCount = bookedCount; }

    public Integer getStoppedCount() { return stoppedCount; }
    public void setStoppedCount(Integer stoppedCount) { this.stoppedCount = stoppedCount; }

    @Override
    public String toString() {
        return "Schedule{" +
                "scheduleId=" + scheduleId +
                ", doctorId=" + doctorId +
                ", deptId=" + deptId +
                ", workDate=" + workDate +
                ", period=" + period +
                ", slotTotal=" + slotTotal +
                ", status=" + status +
                ", doctorName=" + doctorName +
                ", deptName=" + deptName +
                ", availableCount=" + availableCount +
                '}';
    }
}
