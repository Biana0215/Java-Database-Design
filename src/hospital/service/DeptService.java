package hospital.service;

import hospital.dao.DeptDao;
import hospital.entity.Dept;
import hospital.entity.PageResult;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * 科室业务类：双库事务、唯一约束友好提示、UTF-8 字节长度校验与管理员权限校验。
 */
public class DeptService {

    private final DeptDao deptDao = new DeptDao();

    public List<Dept> listAll() {
        try (Connection conn = DBUtil.getConnection()) {
            return deptDao.findAll(conn);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询科室", e), e);
        }
    }

    public PageResult<Dept> searchPage(String keyword, String status, int page, int pageSize) {
        String st = status == null || status.isBlank() ? null : requireStatus(status);
        try (Connection conn = DBUtil.getConnection()) {
            return deptDao.searchPage(conn, keyword, st, page, pageSize);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询科室", e), e);
        }
    }

    public List<Dept> listEnabled() {
        try (Connection conn = DBUtil.getConnection()) {
            return deptDao.findEnabled(conn);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询启用科室", e), e);
        }
    }

    public Dept get(int deptId) {
        if (deptId <= 0) {
            throw new BusinessException("科室编号非法：" + deptId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            Dept dept = deptDao.findById(conn, deptId);
            if (dept == null) {
                throw new BusinessException("科室不存在");
            }
            return dept;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询科室", e), e);
        }
    }

    public int create(Dept dept) {
        return createInternal(dept, null);
    }

    public int create(Dept dept, int operatorId) {
        return createInternal(dept, operatorId);
    }

    private int createInternal(Dept dept, Integer operatorId) {
        if (dept == null) {
            throw new BusinessException("科室信息不能为空");
        }
        String name = requireName(dept.getDeptName());
        String phone = trimToNull(dept.getDeptPhone());
        String location = trimToNull(dept.getLocation());
        validateLengths(name, phone, location);
        String status = dept.getStatus() == null || dept.getStatus().trim().isEmpty()
                ? "启用" : requireStatus(dept.getStatus());

        dept.setDeptName(name);
        dept.setDeptPhone(phone);
        dept.setLocation(location);
        dept.setStatus(status);

        try {
            int deptId = DBUtil.inTransaction(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                if (deptDao.findByName(conn, name) != null) {
                    throw new BusinessException("该科室名称已存在");
                }
                int id = deptDao.insert(conn, dept);
                if (id <= 0) {
                    throw new SQLException("未取回新增科室的编号");
                }
                return id;
            });
            dept.setDeptId(deptId);
            return deptId;
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该科室名称已存在", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("新增科室", e), e);
        }
    }

    public void update(Dept dept) {
        updateInternal(dept, null);
    }

    public void update(Dept dept, int operatorId) {
        updateInternal(dept, operatorId);
    }

    private void updateInternal(Dept dept, Integer operatorId) {
        if (dept == null) {
            throw new BusinessException("科室信息不能为空");
        }
        if (dept.getDeptId() <= 0) {
            throw new BusinessException("科室编号非法：" + dept.getDeptId());
        }
        String name = requireName(dept.getDeptName());
        String phone = trimToNull(dept.getDeptPhone());
        String location = trimToNull(dept.getLocation());
        validateLengths(name, phone, location);

        try {
            DBUtil.inTransactionVoid(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                Dept existing = deptDao.findById(conn, dept.getDeptId());
                if (existing == null) {
                    throw new BusinessException("科室不存在");
                }
                Dept sameName = deptDao.findByName(conn, name);
                if (sameName != null && sameName.getDeptId() != dept.getDeptId()) {
                    throw new BusinessException("该科室名称已存在");
                }
                dept.setDeptName(name);
                dept.setDeptPhone(phone);
                dept.setLocation(location);
                dept.setStatus(existing.getStatus());
                if (!deptDao.update(conn, dept)) {
                    throw new BusinessException("科室信息修改失败，请刷新后重试");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该科室名称已存在", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("修改科室", e), e);
        }
    }

    public void changeStatus(int deptId, String status) {
        changeStatusInternal(deptId, status, null);
    }

    public void changeStatus(int deptId, String status, int operatorId) {
        changeStatusInternal(deptId, status, operatorId);
    }

    private void changeStatusInternal(int deptId, String status, Integer operatorId) {
        if (deptId <= 0) {
            throw new BusinessException("科室编号非法：" + deptId);
        }
        String value = requireStatus(status);

        try {
            DBUtil.inTransactionVoid(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireAdmin(conn, operatorId);
                }
                if (deptDao.findById(conn, deptId) == null) {
                    throw new BusinessException("科室不存在");
                }
                if (!deptDao.updateStatus(conn, deptId, value)) {
                    throw new BusinessException("科室状态修改失败，请刷新后重试");
                }
            });
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("修改科室状态", e), e);
        }
    }

    private void validateLengths(String name, String phone, String location) {
        try {
            DBUtil.checkUtf8MaxBytes(name, 60, "科室名称");
            DBUtil.checkUtf8MaxBytes(phone, 20, "科室电话");
            DBUtil.checkUtf8MaxBytes(location, 100, "科室位置");
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
    }

    private String requireName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw new BusinessException("科室名称不能为空");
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

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
