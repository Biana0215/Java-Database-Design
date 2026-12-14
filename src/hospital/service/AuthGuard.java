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

    static int requireDoctorId(Connection conn, int operatorId) throws SQLException {
        SysUser user = USER_DAO.findById(conn, operatorId);
        if (user == null || !"启用".equals(user.getStatus())
                || !"医生".equals(user.getRole()) || user.getDoctorId() == null) {
            throw new BusinessException("请使用已启用且已关联医生的账号");
        }
        return user.getDoctorId();
    }
}
