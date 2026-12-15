package hospital.service;

import hospital.dao.DoctorDao;
import hospital.dao.PatientDao;
import hospital.dao.SysUserDao;
import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.entity.SysUser;
import hospital.util.DBUtil;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * 系统用户业务类：登录、自助注册、改密、分页用户管理、管理员权限校验与内置 admin 保护。
 */
public class SysUserService {

    private final SysUserDao userDao = new SysUserDao();
    private final DoctorDao doctorDao = new DoctorDao();

    public SysUser login(String username, String rawPassword) {
        String name = username == null ? "" : username.trim();
        if (name.isEmpty() || rawPassword == null || rawPassword.isEmpty()) {
            throw new BusinessException("用户名或密码错误");
        }

        try (Connection conn = DBUtil.getConnection()) {
            SysUser user = userDao.findByUsername(conn, name);
            if (user == null || !sha256(rawPassword).equalsIgnoreCase(user.getPwdHash())) {
                throw new BusinessException("用户名或密码错误");
            }
            if (!"启用".equals(user.getStatus())) {
                throw new BusinessException("该账号尚未启用或已停用，请联系管理员");
            }
            user.setPwdHash(null);
            return user;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("登录", e), e);
        }
    }

    /** 患者档案与账号在同一事务创建，任何失败均整体回滚。 */
    public int register(String username, String password, String confirmation, Patient patient) {
        String name = requireUsername(username);
        if ("admin".equalsIgnoreCase(name)) throw new BusinessException("admin 为系统保留账号");
        requireNewPassword(password, confirmation);
        PatientService.validateRegistrationProfile(patient);
        try {
            return DBUtil.inTransaction(conn -> {
                requirePatientSchema(conn);
                if (userDao.findByUsername(conn, name) != null) throw new BusinessException("该用户名已存在");
                PatientDao patients = new PatientDao();
                if (patient.getIdCard() != null && patients.findByIdCard(conn, patient.getIdCard()) != null) {
                    throw new BusinessException("该证件号已建档，请联系管理员核验身份后关联账号");
                }
                int patientId = patients.insert(conn, patient);
                if (patientId <= 0) throw new SQLException("未取回患者编号");
                SysUser user = new SysUser(0, name, sha256(password), "患者", null, "启用");
                user.setPatientId(patientId);
                int userId = userDao.insert(conn, user);
                if (userId <= 0) throw new SQLException("未取回用户编号");
                return userId;
            });
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) throw new BusinessException("用户名或证件号已存在，请核对后重试", e);
            throw new BusinessException(DBUtil.friendlySqlMessage("注册患者账号", e), e);
        }
    }

    private void requirePatientSchema(Connection conn) throws SQLException {
        if (!userDao.supportsPatientAccounts(conn)) {
            throw new BusinessException("数据库尚未升级患者账号结构，请先执行 sql/07_upgrade_patient_accounts 对应数据库的脚本");
        }
    }

    /** 管理员核验身份后，设置角色及唯一关联档案。 */
    public void changeRole(int userId, String role, Integer doctorId, Integer patientId, int operatorId) {
        String checkedRole = requireRole(role);
        Integer doctor = "医生".equals(checkedRole) ? doctorId : null;
        Integer patient = "患者".equals(checkedRole) ? patientId : null;
        try {
            DBUtil.inTransactionVoid(conn -> {
                AuthGuard.requireAdmin(conn, operatorId);
                requirePatientSchema(conn);
                SysUser target = userDao.findById(conn, userId);
                if (target == null) throw new BusinessException("用户不存在");
                if ("admin".equalsIgnoreCase(target.getUsername())) throw new BusinessException("内置 admin 的角色不可修改");
                if (userId == operatorId) throw new BusinessException("不能修改当前登录账号的角色，请使用其他管理员账号操作");
                if ("医生".equals(checkedRole) && (doctor == null || doctor <= 0 || doctorDao.findById(conn, doctor) == null)) {
                    throw new BusinessException("医生角色必须关联有效医生编号");
                }
                if ("患者".equals(checkedRole)) requirePatientProfile(conn, patient);
                if ("管理员".equals(target.getRole()) && "启用".equals(target.getStatus())
                        && !"管理员".equals(checkedRole) && userDao.countEnabledAdmins(conn) <= 1) {
                    throw new BusinessException("至少保留一个启用的管理员");
                }
                if (!userDao.updateRole(conn, userId, checkedRole, doctor, patient)) throw new BusinessException("角色修改失败，请刷新后重试");
            });
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) throw new BusinessException("该患者档案已关联其他账号", e);
            throw new BusinessException(DBUtil.friendlySqlMessage("修改账号角色", e), e);
        }
    }

    public void changePassword(int userId, String current, String password, String confirmation) {
        if (userId <= 0 || current == null || current.isEmpty()) {
            throw new BusinessException("请输入当前密码");
        }
        requireNewPassword(password, confirmation);
        if (current.equals(password)) {
            throw new BusinessException("新密码不能与当前密码相同");
        }
        try (Connection conn = DBUtil.getConnection()) {
            if (!userDao.changePassword(conn, userId, sha256(current), sha256(password))) {
                throw new BusinessException("当前密码不正确或账号已停用");
            }
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("修改密码", e), e);
        }
    }

    public List<SysUser> listAll() {
        try (Connection conn = DBUtil.getConnection()) {
            List<SysUser> users = userDao.findAll(conn);
            for (SysUser user : users) {
                user.setPwdHash(null);
            }
            return users;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询用户", e), e);
        }
    }

    public PageResult<SysUser> searchPage(String keyword, String role, String status, int page, int pageSize) {
        String r = role == null || role.isBlank() ? null : requireRole(role);
        String s = status == null || status.isBlank() ? null : requireStatus(status);
        try (Connection conn = DBUtil.getConnection()) {
            PageResult<SysUser> res = userDao.searchPage(conn, keyword, r, s, page, pageSize);
            for (SysUser user : res.items()) {
                user.setPwdHash(null);
            }
            return res;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("分页查询用户", e), e);
        }
    }

    private void requirePatientProfile(Connection conn, Integer id) throws SQLException {
        if (id == null || id <= 0 || new PatientDao().findById(conn, id) == null) {
            throw new BusinessException("患者角色必须关联已核验的有效患者编号");
        }
    }

    public int create(SysUser user, String rawPassword, int operatorId) {
        if (user == null) {
            throw new BusinessException("用户信息不能为空");
        }
        String username = requireUsername(user.getUsername());
        if ("admin".equalsIgnoreCase(username)) {
            throw new BusinessException("admin 为系统保留账号，不能重复注册或占用");
        }
        requireStrongEnoughPassword(rawPassword);
        String role = requireRole(user.getRole());
        String status = (user.getStatus() == null || user.getStatus().trim().isEmpty()
                ? "启用" : requireStatus(user.getStatus()));
        Integer patientId = "患者".equals(role) ? user.getPatientId() : null;
        Integer doctorId = "医生".equals(role) ? user.getDoctorId() : null;
        if ("医生".equals(role) && (doctorId == null || doctorId <= 0)) {
            throw new BusinessException("医生角色必须关联一位具体医生");
        }

        user.setUsername(username);
        user.setRole(role);
        user.setStatus(status);
        user.setDoctorId(doctorId);
        user.setPatientId(patientId);
        user.setPwdHash(sha256(rawPassword));

        try {
            int userId = DBUtil.inTransaction(conn -> {
                AuthGuard.requireAdmin(conn, operatorId);
                if ("患者".equals(role)) {
                    requirePatientSchema(conn);
                    requirePatientProfile(conn, patientId);
                }
                if (doctorId != null && doctorDao.findById(conn, doctorId) == null) {
                    throw new BusinessException("关联的医生不存在");
                }
                int id = userDao.insert(conn, user);
                if (id <= 0) {
                    throw new SQLException("未取回新增用户的编号");
                }
                return id;
            });
            user.setUserId(userId);
            user.setPwdHash(null);
            return userId;
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该用户名已存在或患者档案已关联其他账号", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("新增用户", e), e);
        } finally {
            user.setPwdHash(null);
        }
    }

    public void rename(int userId, String username, int operatorId) {
        if (userId <= 0) {
            throw new BusinessException("用户编号非法：" + userId);
        }
        String updated = requireUsername(username);
        try {
            DBUtil.inTransactionVoid(conn -> {
                AuthGuard.requireAdmin(conn, operatorId);
                SysUser target = userDao.findById(conn, userId);
                if (target == null) {
                    throw new BusinessException("用户不存在");
                }
                if ("admin".equalsIgnoreCase(updated) || "admin".equalsIgnoreCase(target.getUsername())) {
                    throw new BusinessException("admin 是内置管理专用账号，不能更改或占用该名称");
                }
                if (!userDao.updateUsername(conn, userId, updated)) {
                    throw new BusinessException("用户不存在");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该用户名已存在", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("修改用户名", e), e);
        }
    }

    public void changeStatus(int userId, String status, int operatorId) {
        if (userId <= 0) {
            throw new BusinessException("用户编号非法：" + userId);
        }
        String value = requireStatus(status);
        try {
            DBUtil.inTransactionVoid(conn -> {
                AuthGuard.requireAdmin(conn, operatorId);
                SysUser target = userDao.findById(conn, userId);
                if (target == null) {
                    throw new BusinessException("用户不存在");
                }
                if ("停用".equals(value)) {
                    if ("admin".equalsIgnoreCase(target.getUsername())) {
                        throw new BusinessException("内置 admin 管理员账号不可停用");
                    }
                    if (operatorId == userId) {
                        throw new BusinessException("不能停用当前正在登录的本人账号");
                    }
                    if ("管理员".equals(target.getRole()) && "启用".equals(target.getStatus())
                            && userDao.countEnabledAdmins(conn) <= 1) {
                        throw new BusinessException("系统至少需保留一个启用状态的管理员账号");
                    }
                }
                if (!userDao.updateStatus(conn, userId, value)) {
                    throw new BusinessException("用户状态修改失败，请刷新后重试");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("修改用户状态", e), e);
        }
    }

    public void resetPassword(int userId, String rawPassword, int operatorId) {
        if (userId <= 0) {
            throw new BusinessException("用户编号非法：" + userId);
        }
        requireStrongEnoughPassword(rawPassword);
        String hash = sha256(rawPassword);

        try {
            DBUtil.inTransactionVoid(conn -> {
                AuthGuard.requireAdmin(conn, operatorId);
                SysUser target = userDao.findById(conn, userId);
                if (target == null) throw new BusinessException("用户不存在");
                if (userId == operatorId || "admin".equalsIgnoreCase(target.getUsername())) {
                    throw new BusinessException("当前账号和内置 admin 只能通过「修改密码」验证原密码后改密");
                }
                if (!userDao.updatePassword(conn, userId, hash)) {
                    throw new BusinessException("密码重置失败，请刷新后重试");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("重置密码", e), e);
        }
    }

    private static void requireStrongEnoughPassword(String password) {
        if (password == null || password.isBlank() || password.length() < 6) {
            throw new BusinessException("密码至少 6 位，且不能全为空白");
        }
    }

    private static void requireNewPassword(String password, String confirmation) {
        requireStrongEnoughPassword(password);
        if (!password.equals(confirmation)) {
            throw new BusinessException("两次输入的密码不一致");
        }
    }

    private String requireUsername(String username) {
        String name = requireText(username, "用户名不能为空");
        if (name.isBlank() || name.getBytes(StandardCharsets.UTF_8).length > 30) {
            throw new BusinessException("用户名不能为空，且不能超过 30 字节（最多 10 个汉字）");
        }
        return name;
    }

    private static String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException("密码摘要计算失败", e);
        }
    }

    private String requireText(String value, String message) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessException(message);
        }
        return trimmed;
    }

    private String requireRole(String role) {
        String value = role == null ? "" : role.trim();
        if (value.isEmpty()) {
            throw new BusinessException("用户角色不能为空");
        }
        if (!"挂号员".equals(value) && !"医生".equals(value) && !"管理员".equals(value) && !"患者".equals(value)) {
            throw new BusinessException("角色值非法：" + value);
        }
        return value;
    }

    private String requireStatus(String status) {
        String value = status == null ? "" : status.trim();
        if (value.isEmpty()) {
            throw new BusinessException("状态值不能为空");
        }
        if (!"启用".equals(value) && !"停用".equals(value)) {
            throw new BusinessException("状态值非法：" + value);
        }
        return value;
    }
}
