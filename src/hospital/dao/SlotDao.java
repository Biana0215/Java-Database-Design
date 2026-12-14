package hospital.dao;

import hospital.entity.Slot;
import hospital.entity.SlotDetail;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * 号源数据访问类（双库兼容：openGauss + MySQL 8.4）。
 * batchInsert 改为单次多行 INSERT，大幅降低远端数据库建班耗时。
 */
public class SlotDao {

    public List<Slot> findBySchedule(Connection conn, int scheduleId) throws SQLException {
        String sql = "select slot_id, schedule_id, seq_no, status "
                + "from slot where schedule_id=? order by seq_no";
        List<Slot> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    /**
     * 查询某排班下的号源明细，并关联当前有效挂号单（已挂号/已就诊）的患者及收费状态。
     */
    public List<SlotDetail> findDetailsBySchedule(Connection conn, int scheduleId) throws SQLException {
        String sql = "select sl.slot_id, sl.schedule_id, sl.seq_no, sl.status as slot_status, "
                + "r.reg_id, p.patient_name, r.status as reg_status, c.status as charge_status "
                + "from slot sl "
                + "left join registration r on r.slot_id=sl.slot_id and r.status in ('已挂号', '已就诊') "
                + "left join patient p on p.patient_id=r.patient_id "
                + "left join charge c on c.reg_id=r.reg_id "
                + "where sl.schedule_id=? order by sl.seq_no";
        List<SlotDetail> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int regIdRaw = rs.getInt("reg_id");
                    Integer regId = rs.wasNull() ? null : regIdRaw;
                    list.add(new SlotDetail(
                            rs.getInt("slot_id"),
                            rs.getInt("schedule_id"),
                            rs.getInt("seq_no"),
                            rs.getString("slot_status"),
                            regId,
                            rs.getString("patient_name"),
                            rs.getString("reg_status"),
                            rs.getString("charge_status")
                    ));
                }
            }
        }
        return list;
    }

    public List<Slot> findAvailable(Connection conn, int scheduleId) throws SQLException {
        String sql = "select slot_id, schedule_id, seq_no, status "
                + "from slot where schedule_id=? and status='可挂' order by seq_no";
        List<Slot> list = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public int countAvailable(Connection conn, int scheduleId) throws SQLException {
        String sql = "select count(*) from slot where schedule_id=? and status='可挂'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public Slot findById(Connection conn, int slotId) throws SQLException {
        String sql = "select slot_id, schedule_id, seq_no, status from slot where slot_id=?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, slotId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /**
     * 单次多行 INSERT 批量生成 1..total 号源（openGauss 与 MySQL 8.4 均原生支持），
     * 将 30~100 次远端往返缩减为 1 次网络往返。
     */
    public int batchInsert(Connection conn, int scheduleId, int total) throws SQLException {
        if (total <= 0) {
            return 0;
        }
        StringBuilder sql = new StringBuilder("insert into slot (schedule_id, seq_no, status) values ");
        for (int i = 0; i < total; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(?, ?, '可挂')");
        }
        try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int seqNo = 1; seqNo <= total; seqNo++) {
                int base = (seqNo - 1) * 2;
                ps.setInt(base + 1, scheduleId);
                ps.setInt(base + 2, seqNo);
            }
            return ps.executeUpdate();
        }
    }

    public boolean markUsed(Connection conn, int slotId) throws SQLException {
        String sql = "update slot set status='已挂' where slot_id=? and status='可挂'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, slotId);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean release(Connection conn, int slotId, boolean stopped) throws SQLException {
        String sql = "update slot set status=? where slot_id=? and status='已挂'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, stopped ? "停用" : "可挂");
            ps.setInt(2, slotId);
            return ps.executeUpdate() > 0;
        }
    }

    public int disableAvailableBySchedule(Connection conn, int scheduleId) throws SQLException {
        String sql = "update slot set status='停用' where schedule_id=? and status='可挂'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, scheduleId);
            return ps.executeUpdate();
        }
    }

    private Slot mapRow(ResultSet rs) throws SQLException {
        Slot slot = new Slot();
        slot.setSlotId(rs.getInt("slot_id"));
        slot.setScheduleId(rs.getInt("schedule_id"));
        slot.setSeqNo(rs.getInt("seq_no"));
        slot.setStatus(rs.getString("status"));
        return slot;
    }
}
