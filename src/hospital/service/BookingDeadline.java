package hospital.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** 门诊以应用主机的本地时间判定挂号截止，达到截止时间即关闭选号。 */
public final class BookingDeadline {
    private BookingDeadline() {
    }

    public static LocalTime cutoffFor(String period) {
        return switch (period) {
            case "上午" -> LocalTime.NOON;
            case "下午" -> LocalTime.of(18, 0);
            default -> throw new IllegalArgumentException("未知出诊时段：" + period);
        };
    }

    public static boolean isOpen(LocalDate workDate, String period, LocalDateTime now) {
        return now.isBefore(workDate.atTime(cutoffFor(period)));
    }
}
