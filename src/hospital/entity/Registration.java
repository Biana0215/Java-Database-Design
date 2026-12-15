package hospital.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 挂号单实体，对应 registration 表。
 * 展示字段由查询联表回填，不参与 INSERT/UPDATE。
 */
public class Registration {

    private int regId;
    private int patientId;
    private int slotId;
    private LocalDateTime regTime;
    private String regType;
    private BigDecimal regFee;
    private BigDecimal baseRegFee;
    private String feeAdjustReason;
    private String refundOperatorName;
    private BigDecimal chargedAmount;
    private String chargeStatus;
    private String status;
    private Integer operatorId;
    private LocalDateTime refundTime;
    private String refundReason;

    // 联表展示字段
    private String patientName;
    private String patientGender;
    private String patientPhone;
    private int doctorId;
    private String doctorName;
    private String deptName;
    private LocalDate workDate;
    private String period;
    private Integer slotSeqNo;
    private String scheduleStatus;
    private String operatorName;
    private String chargePayMethod;
    private LocalDateTime chargePayTime;
    private LocalDateTime chargeRefundTime;

    public Registration() {
    }

    public Registration(int regId, int patientId, int slotId, LocalDateTime regTime,
                        String regType, BigDecimal regFee, String status, Integer operatorId,
                        LocalDateTime refundTime, String refundReason) {
        this.regId = regId;
        this.patientId = patientId;
        this.slotId = slotId;
        this.regTime = regTime;
        this.regType = regType;
        this.regFee = regFee;
        this.status = status;
        this.operatorId = operatorId;
        this.refundTime = refundTime;
        this.refundReason = refundReason;
    }

    public int getRegId() { return regId; }
    public void setRegId(int regId) { this.regId = regId; }

    public int getPatientId() { return patientId; }
    public void setPatientId(int patientId) { this.patientId = patientId; }

    public int getSlotId() { return slotId; }
    public void setSlotId(int slotId) { this.slotId = slotId; }

    public LocalDateTime getRegTime() { return regTime; }
    public void setRegTime(LocalDateTime regTime) { this.regTime = regTime; }

    public String getRegType() { return regType; }
    public void setRegType(String regType) { this.regType = regType; }

    public BigDecimal getRegFee() { return regFee; }
    public void setRegFee(BigDecimal regFee) { this.regFee = regFee; }

    public BigDecimal getBaseRegFee() { return baseRegFee; }
    public void setBaseRegFee(BigDecimal baseRegFee) { this.baseRegFee = baseRegFee; }

    public String getFeeAdjustReason() { return feeAdjustReason; }
    public void setFeeAdjustReason(String feeAdjustReason) { this.feeAdjustReason = feeAdjustReason; }

    public String getRefundOperatorName() { return refundOperatorName; }
    public void setRefundOperatorName(String refundOperatorName) { this.refundOperatorName = refundOperatorName; }

    public BigDecimal getChargedAmount() { return chargedAmount; }
    public void setChargedAmount(BigDecimal chargedAmount) { this.chargedAmount = chargedAmount; }

    public String getChargeStatus() { return chargeStatus; }
    public void setChargeStatus(String chargeStatus) { this.chargeStatus = chargeStatus; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Integer getOperatorId() { return operatorId; }
    public void setOperatorId(Integer operatorId) { this.operatorId = operatorId; }

    public LocalDateTime getRefundTime() { return refundTime; }
    public void setRefundTime(LocalDateTime refundTime) { this.refundTime = refundTime; }

    public String getRefundReason() { return refundReason; }
    public void setRefundReason(String refundReason) { this.refundReason = refundReason; }

    public String getPatientName() { return patientName; }
    public void setPatientName(String patientName) { this.patientName = patientName; }

    public String getPatientGender() { return patientGender; }
    public void setPatientGender(String patientGender) { this.patientGender = patientGender; }

    public String getPatientPhone() { return patientPhone; }
    public void setPatientPhone(String patientPhone) { this.patientPhone = patientPhone; }

    public int getDoctorId() { return doctorId; }
    public void setDoctorId(int doctorId) { this.doctorId = doctorId; }

    public String getDoctorName() { return doctorName; }
    public void setDoctorName(String doctorName) { this.doctorName = doctorName; }

    public String getDeptName() { return deptName; }
    public void setDeptName(String deptName) { this.deptName = deptName; }

    public LocalDate getWorkDate() { return workDate; }
    public void setWorkDate(LocalDate workDate) { this.workDate = workDate; }

    public String getPeriod() { return period; }
    public void setPeriod(String period) { this.period = period; }

    public Integer getSlotSeqNo() { return slotSeqNo; }
    public void setSlotSeqNo(Integer slotSeqNo) { this.slotSeqNo = slotSeqNo; }

    public String getScheduleStatus() { return scheduleStatus; }
    public void setScheduleStatus(String scheduleStatus) { this.scheduleStatus = scheduleStatus; }

    public String getOperatorName() { return operatorName; }
    public void setOperatorName(String operatorName) { this.operatorName = operatorName; }

    public String getChargePayMethod() { return chargePayMethod; }
    public void setChargePayMethod(String chargePayMethod) { this.chargePayMethod = chargePayMethod; }

    public LocalDateTime getChargePayTime() { return chargePayTime; }
    public void setChargePayTime(LocalDateTime chargePayTime) { this.chargePayTime = chargePayTime; }

    public LocalDateTime getChargeRefundTime() { return chargeRefundTime; }
    public void setChargeRefundTime(LocalDateTime chargeRefundTime) { this.chargeRefundTime = chargeRefundTime; }

    @Override
    public String toString() {
        return "Registration{" +
                "regId=" + regId +
                ", patientId=" + patientId +
                ", slotId=" + slotId +
                ", regTime=" + regTime +
                ", regType=" + regType +
                ", regFee=" + regFee +
                ", status=" + status +
                ", patientName=" + patientName +
                ", doctorName=" + doctorName +
                ", workDate=" + workDate +
                ", period=" + period +
                '}';
    }
}
