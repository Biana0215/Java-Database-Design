package hospital.service;

import hospital.dao.SysUserDao;
import hospital.entity.SysUser;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * 后端角色与账号状态统一鉴权守卫，避免仅靠前端菜单隐藏控制权限。
 */
final class AuthGuard {

    private static final SysUserDao USER_DAO = new SysUserDao();

    private AuthGuard() {
    }

    static SysUser requireAdmin(Connection conn, int operatorId) throws SQLException {
        SysUser user = USER_DAO.findById(conn, operatorId);
        if (user == null || !"启用".equals(user.getStatus()) || !"管理员".equals(user.getRole())) {
            throw new BusinessException("仅已启用的管理员账号可执行此操作");
        }
        return user;
    }

    static SysUser requireRegistrationOperator(Connection conn, int operatorId) throws SQLException {
        SysUser user = USER_DAO.findById(conn, operatorId);
        if (user == null || !"启用".equals(user.getStatus())
                || (!"挂号员".equals(user.getRole()) && !"管理员".equals(user.getRole()))) {
            throw new BusinessException("当前账号没有挂号、患者建档、收费或退号权限");
        }
        return user;
    }

    static SysUser requirePatient(Connection conn, int userId) throws SQLException {
        SysUser user = USER_DAO.findById(conn, userId);
        if (user == null || !"启用".equals(user.getStatus()) || !"患者".equals(user.getRole())
                || user.getPatientId() == null) {
            throw new BusinessException("请使用已启用且已关联患者档案的患者账号");
        }
        return user;
    }

    static SysUser requireEnabled(Connection conn, int userId) throws SQLException {
        SysUser user = USER_DAO.findById(conn, userId);
        if (user == null || !"启用".equals(user.getStatus())) throw new BusinessException("登录状态已失效");
        return user;
    }

    static SysUser requireBookingOperator(Connection conn, int userId) throws SQLException {
        SysUser user = requireEnabled(conn, userId);
        if (!("患者".equals(user.getRole()) || "管理员".equals(user.getRole()) || "挂号员".equals(user.getRole()))) {
            throw new BusinessException("当前账号没有挂号、付款或退号权限");
        }
        if ("患者".equals(user.getRole()) && user.getPatientId() == null) throw new BusinessException("账号尚未关联患者档案");
        return user;
    }

    static void requirePatientAccess(SysUser user, int patientId) {
        if ("患者".equals(user.getRole()) && !Integer.valueOf(patientId).equals(user.getPatientId())) {
            throw new BusinessException("仅可操作本人挂号记录");
        }
    }

    static int requireDoctorId(Connection conn, int operatorId) throws SQLException {
        SysUser user = USER_DAO.findById(conn, operatorId);
        if (user == null || !"启用".equals(user.getStatus())
                || !"医生".equals(user.getRole()) || user.getDoctorId() == null) {
            throw new BusinessException("请使用已启用且已关联医生的账号");
        }
        return user.getDoctorId();
    }
}
