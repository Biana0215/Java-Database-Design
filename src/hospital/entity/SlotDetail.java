package hospital.entity;

/**
 * 号源明细视图对象：展示号源序号、状态以及当前有效挂号单的简要归属信息。
 */
public record SlotDetail(
        int slotId,
        int scheduleId,
        int seqNo,
        String slotStatus,
        Integer regId,
        String patientName,
        String regStatus,
        String chargeStatus
) {
}
