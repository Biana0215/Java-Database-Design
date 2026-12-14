package hospital.entity.stat;

import java.math.BigDecimal;

public record DailyPaymentStat(String method, int paymentCount, BigDecimal paymentAmount,
                               int refundCount, BigDecimal refundAmount) {
    public BigDecimal netAmount() {
        return paymentAmount.subtract(refundAmount);
    }
}
