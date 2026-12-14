package hospital.service;

import hospital.dao.SlotDao;
import hospital.entity.Slot;
import hospital.entity.SlotDetail;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * 号源查询业务类。
 */
public class SlotService {

    private final SlotDao slotDao = new SlotDao();

    public List<Slot> listBySchedule(int scheduleId) {
        if (scheduleId <= 0) {
            throw new BusinessException("排班编号非法：" + scheduleId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return slotDao.findBySchedule(conn, scheduleId);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询号源", e), e);
        }
    }

    public List<SlotDetail> listDetailsBySchedule(int scheduleId) {
        if (scheduleId <= 0) {
            throw new BusinessException("排班编号非法：" + scheduleId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return slotDao.findDetailsBySchedule(conn, scheduleId);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询号源明细", e), e);
        }
    }

    public List<Slot> listAvailable(int scheduleId) {
        if (scheduleId <= 0) {
            throw new BusinessException("排班编号非法：" + scheduleId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return slotDao.findAvailable(conn, scheduleId);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询可挂号源", e), e);
        }
    }

    public int countAvailable(int scheduleId) {
        if (scheduleId <= 0) {
            throw new BusinessException("排班编号非法：" + scheduleId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return slotDao.countAvailable(conn, scheduleId);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("统计剩余号源", e), e);
        }
    }
}
