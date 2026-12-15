package hospital.service;

import hospital.dao.PatientDao;
import hospital.entity.PageResult;
import hospital.entity.Patient;
import hospital.util.DBUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 患者业务类：支持双库真分页、证件号查重、字节长度与出生日期校验、以及挂号员/管理员鉴权。
 */
public class PatientService {

    private final PatientDao patientDao = new PatientDao();

    public Patient get(int patientId) {
        if (patientId <= 0) {
            throw new BusinessException("患者编号非法：" + patientId);
        }
        try (Connection conn = DBUtil.getConnection()) {
            Patient patient = patientDao.findById(conn, patientId);
            if (patient == null) {
                throw new BusinessException("患者不存在");
            }
            return patient;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询患者", e), e);
        }
    }

    public Patient getByIdCard(String idCard) {
        String value = idCard == null ? "" : idCard.trim();
        if (value.isEmpty()) {
            throw new BusinessException("证件号不能为空");
        }
        try (Connection conn = DBUtil.getConnection()) {
            Patient patient = patientDao.findByIdCard(conn, value);
            if (patient == null) {
                throw new BusinessException("该证件号未建档");
            }
            return patient;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询患者", e), e);
        }
    }

    public List<Patient> search(String keyword) {
        String value = keyword == null ? null : keyword.trim();
        if (value != null && value.isEmpty()) {
            value = null;
        }
        try (Connection conn = DBUtil.getConnection()) {
            return patientDao.search(conn, value);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询患者", e), e);
        }
    }

    public PageResult<Patient> searchPage(String keyword, String gender, int page, int pageSize) {
        String normalizedGender = normalizeGender(gender);
        try (Connection conn = DBUtil.getConnection()) {
            return patientDao.searchPage(conn, keyword, normalizedGender, page, pageSize);
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("分页查询患者", e), e);
        }
    }

    public Patient getOwn(int userId) {
        try (Connection conn = DBUtil.getConnection()) {
            int patientId = AuthGuard.requirePatient(conn, userId).getPatientId();
            Patient patient = patientDao.findById(conn, patientId);
            if (patient == null) throw new BusinessException("关联的患者档案不存在，请联系管理员");
            return patient;
        } catch (SQLException e) {
            throw new BusinessException(DBUtil.friendlySqlMessage("查询本人档案", e), e);
        }
    }

    static void validateRegistrationProfile(Patient p) {
        if (p == null) throw new BusinessException("请填写就诊人资料");
        PatientService service = new PatientService();
        p.setPatientName(service.requireText(p.getPatientName(), "就诊人姓名不能为空"));
        p.setGender(service.normalizeGender(p.getGender()));
        p.setIdCard(service.trimToNull(p.getIdCard()));
        p.setPhone(service.requireText(p.getPhone(), "联系电话不能为空"));
        p.setAddress(service.trimToNull(p.getAddress()));
        service.validateBirthDate(p.getBirthDate());
        service.validateLengths(p.getPatientName(), p.getIdCard(), p.getPhone(), p.getAddress());
        p.setCreateTime(LocalDateTime.now());
    }

    public int create(Patient p) {
        return createInternal(p, null);
    }

    public int create(Patient p, int operatorId) {
        return createInternal(p, operatorId);
    }

    private int createInternal(Patient p, Integer operatorId) {
        if (p == null) {
            throw new BusinessException("患者信息不能为空");
        }
        String name = requireText(p.getPatientName(), "患者姓名不能为空");
        String idCard = trimToNull(p.getIdCard());
        String gender = normalizeGender(p.getGender());
        String phone = trimToNull(p.getPhone());
        String address = trimToNull(p.getAddress());
        validateBirthDate(p.getBirthDate());
        validateLengths(name, idCard, phone, address);

        p.setPatientName(name);
        p.setIdCard(idCard);
        p.setGender(gender);
        p.setPhone(phone);
        p.setAddress(address);
        if (p.getCreateTime() == null) {
            p.setCreateTime(LocalDateTime.now());
        }

        try {
            int patientId = DBUtil.inTransaction(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireRegistrationOperator(conn, operatorId);
                }
                if (idCard != null && patientDao.findByIdCard(conn, idCard) != null) {
                    throw new BusinessException("该证件号已建档");
                }
                int id = patientDao.insert(conn, p);
                if (id <= 0) {
                    throw new SQLException("未取回新增患者的编号");
                }
                return id;
            });
            p.setPatientId(patientId);
            return patientId;
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该证件号已建档", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("新建患者", e), e);
        }
    }

    public void update(Patient p) {
        updateInternal(p, null);
    }

    public void update(Patient p, int operatorId) {
        updateInternal(p, operatorId);
    }

    private void updateInternal(Patient p, Integer operatorId) {
        if (p == null) {
            throw new BusinessException("患者信息不能为空");
        }
        if (p.getPatientId() <= 0) {
            throw new BusinessException("患者编号非法：" + p.getPatientId());
        }
        String name = requireText(p.getPatientName(), "患者姓名不能为空");
        String gender = normalizeGender(p.getGender());
        String phone = trimToNull(p.getPhone());
        String address = trimToNull(p.getAddress());
        validateBirthDate(p.getBirthDate());
        validateLengths(name, null, phone, address);

        try {
            Patient updated = DBUtil.inTransaction(conn -> {
                if (operatorId != null) {
                    AuthGuard.requireRegistrationOperator(conn, operatorId);
                }
                Patient existing = patientDao.findById(conn, p.getPatientId());
                if (existing == null) {
                    throw new BusinessException("患者不存在");
                }
                existing.setPatientName(name);
                existing.setGender(gender);
                existing.setBirthDate(p.getBirthDate());
                existing.setPhone(phone);
                existing.setAddress(address);
                if (!patientDao.update(conn, existing)) {
                    throw new BusinessException("患者信息修改失败，请刷新后重试");
                }
                return existing;
            });
            p.setPatientName(updated.getPatientName());
            p.setGender(updated.getGender());
            p.setPhone(updated.getPhone());
            p.setAddress(updated.getAddress());
            p.setIdCard(updated.getIdCard());
            p.setCreateTime(updated.getCreateTime());
        } catch (BusinessException e) {
            throw e;
        } catch (SQLException e) {
            if (DBUtil.isUniqueViolation(e)) {
                throw new BusinessException("该证件号已建档", e);
            }
            throw new BusinessException(DBUtil.friendlySqlMessage("修改患者", e), e);
        }
    }

    private void validateBirthDate(LocalDate birthDate) {
        if (birthDate != null && birthDate.isAfter(LocalDate.now())) {
            throw new BusinessException("出生日期不能晚于今天");
        }
    }

    private void validateLengths(String name, String idCard, String phone, String address) {
        try {
            DBUtil.checkUtf8MaxBytes(name, 60, "患者姓名");
            DBUtil.checkUtf8MaxBytes(idCard, 30, "证件号");
            DBUtil.checkUtf8MaxBytes(phone, 20, "联系电话");
            DBUtil.checkUtf8MaxBytes(address, 200, "住址");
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

    private String normalizeGender(String gender) {
        String value = trimToNull(gender);
        if (value != null && !"男".equals(value) && !"女".equals(value)) {
            throw new BusinessException("性别值非法：" + value);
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
