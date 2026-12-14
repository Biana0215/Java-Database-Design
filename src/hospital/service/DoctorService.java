package hospital.service;

import hospital.dao.DeptDao;
import hospital.dao.DoctorDao;
import hospital.entity.Dept;
import hospital.entity.Doctor;
import hospital.entity.PageResult;
import hospital.util.DBUtil;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * 医生业务类：分页查询、UTF-8 字节长度校验、科室启用状态校验与管理员权限校验。
 */
public class DoctorService {

    private final DoctorDao doctorDao = new DoctorDao();
    private final DeptDao deptDao = new DeptDao();

    public List<Doctor> listAll() {
        try (Connection conn = DBUtil.getConnection()) {
            return doctorDao.findAll(conn);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询医生", e), e);
        }
    }

    public PageResult<Doctor> searchPage(Integer deptId, String keyword, String status, int page, int pageSize) {
        String st = status == null || status.isBlank() ? null : requireStatus(status);
        try (Connection conn = DBUtil.getConnection()) {
            return doctorDao.searchPage(conn, deptId, keyword, st, page, pageSize);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询医生", e), e);
        }
    }

    public List<Doctor> listByDept(int deptId) {
        if (deptId <= 0) {
            throw new BusinessException("科室编号非法：" + deptId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            return doctorDao.findActiveByDept(conn, deptId);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询科室医生", e), e);
        }
    }

    public Doctor get(int doctorId) {
        if (doctorId <= 0) {
            throw new BusinessException("医生编号非法：" + doctorId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            Doctor doctor = doctorDao.findById(conn, doctorId);
            if (doctor == null) {
                throw new BusinessException("医生不存在");
            }
            return doctor;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询医生", e), e);
        }
    }

    public int create(Doctor d) {
        return createInternal(d, null);
    }

    public int create(Doctor d, int operatorId) {
        return createInternal(d, operatorId);
    }

    private int createInternal(Doctor d, Integer operatorId) {
        if (d == null) {
            throw new BusinessException("医生信息不能为空");
        }
        String name = requireText(d.getDoctorName(), "医生姓名不能为空");
        if (d.getDeptId() <= 0) {
            throw new BusinessException("所属科室不能为空");
        }
        String title = requireTitle(d.getTitle());
        BigDecimal regFee = requireRegFee(d.getRegFee());
        String phone = trimToNull(d.getPhone());
        validateLengths(name, phone);
        String status = d.getStatus() == null || d.getStatus().trim().isEmpty()
                ? "在职" : requireStatus(d.getStatus());

        d.setDoctorName(name);
        d.setTitle(title);
        d.setRegFee(regFee);
        d.setPhone(phone);
        d.setStatus(status);

        try {
            int doctorId = DBUtil.inTransaction(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                Dept dept = deptDao.findById(conn, d.getDeptId());
                if (dept == null) {
                    throw new BusinessException("所属科室不存在");
                }
                if (!"启用".equals(dept.getStatus())) {
                    throw new BusinessException("所属科室已停用，请选择已启用的科室");
                }
                int id = doctorDao.insert(conn, d);
                if (id <= 0) {
                    throw new SQLException("未取回新增医生的编号");
                }
                return id;
            });
            d.setDoctorId(doctorId);
            return doctorId;
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该医生信息已存在", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("新增医生", e), e);
        }
    }

    public void update(Doctor d) {
        updateInternal(d, null);
    }

    public void update(Doctor d, int operatorId) {
        updateInternal(d, operatorId);
    }

    private void updateInternal(Doctor d, Integer operatorId) {
        if (d == null) {
            throw new BusinessException("医生信息不能为空");
        }
        if (d.getDoctorId() <= 0) {
            throw new BusinessException("医生编号非法：" + d.getDoctorId());
        }
        String name = requireText(d.getDoctorName(), "医生姓名不能为空");
        if (d.getDeptId() <= 0) {
            throw new BusinessException("所属科室不能为空");
        }
        String title = requireTitle(d.getTitle());
        BigDecimal regFee = requireRegFee(d.getRegFee());
        String phone = trimToNull(d.getPhone());
        validateLengths(name, phone);

        try {
            DBUtil.inTransactionVoid(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                Doctor existing = doctorDao.findById(conn, d.getDoctorId());
                if (existing == null) {
                    throw new BusinessException("医生不存在");
                }
                Dept targetDept = deptDao.findById(conn, d.getDeptId());
                if (targetDept == null) {
                    throw new BusinessException("所属科室不存在");
                }
                if (existing.getDeptId() != d.getDeptId() && !"启用".equals(targetDept.getStatus())) {
                    throw new BusinessException("目标科室已停用，无法将医生调入停用科室");
                }
                String status = d.getStatus() == null || d.getStatus().trim().isEmpty()
                        ? existing.getStatus() : requireStatus(d.getStatus());

                d.setDoctorName(name);
                d.setTitle(title);
                d.setRegFee(regFee);
                d.setPhone(phone);
                d.setStatus(status);
                if (!doctorDao.update(conn, d)) {
                    throw new BusinessException("医生信息修改失败，请刷新后重试");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该医生信息已存在", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("修改医生", e), e);
        }
    }

    public void changeStatus(int doctorId, String status) {
        changeStatusInternal(doctorId, status, null);
    }

    public void changeStatus(int doctorId, String status, int operatorId) {
        changeStatusInternal(doctorId, status, operatorId);
    }

    private void changeStatusInternal(int doctorId, String status, Integer operatorId) {
        if (doctorId <= 0) {
            throw new BusinessException("医生编号非法：" + doctorId);
        }
        String value = requireStatus(status);
        try {
            DBUtil.inTransactionVoid(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                if (doctorDao.findById(conn, doctorId) == null) {
                    throw new BusinessException("医生不存在");
                }
                if (!doctorDao.updateStatus(conn, doctorId, value)) {
                    throw new BusinessException("医生状态修改失败，请刷新后重试");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("修改医生状态", e), e);
        }
    }

    private void validateLengths(String name, String phone) {
        try {
            DBUtil.checkUtf8MaxBytes(name, 60, "医生姓名");
            DBUtil.checkUtf8MaxBytes(phone, 20, "医生电话");
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
    }

    private String requireText(String value, String message) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.isEmpty()) {
            throw new BusinessException(message);
        }
        return trimmed;
    }

    private String requireTitle(String title) {
        String value = title == null ? "" : title.trim();
        if (value.isEmpty()) {
            throw new BusinessException("职称不能为空");
        }
        if (!"主任医师".equals(value) && !"副主任医师".equals(value)
                && !"主治医师".equals(value) && !"住院医师".equals(value)) {
            throw new BusinessException("职称值非法：" + value);
        }
        return value;
    }

    private BigDecimal requireRegFee(BigDecimal regFee) {
        if (regFee == null) {
            throw new BusinessException("挂号费不能为空");
        }
        if (regFee.compareTo(BigDecimal.ZERO) <= 0
                || regFee.compareTo(new BigDecimal("999999.99")) > 0
                || regFee.stripTrailingZeros().scale() > 2) {
            throw new BusinessException("挂号费必须在 0.01 至 999999.99 元之间，且最多两位小数");
        }
        return regFee.setScale(2, RoundingMode.HALF_UP);
    }

    private String requireStatus(String status) {
        String value = status == null ? "" : status.trim();
        if (value.isEmpty()) {
            throw new BusinessException("状态值不能为空");
        }
        if (!"在职".equals(value) && !"离职".equals(value)) {
            throw new BusinessException("状态值非法：" + value);
        }
        return value;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
