package com.xuelian.edumate.common;

import com.xuelian.edumate.meta.MetaService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 行级权限校验（需求 7.2）：学生只能访问本人数据，教师只能访问绑定班级，管理员不受限。
 */
@Component
public class Guard {

    private final Sql sql;
    private final MetaService meta;

    public Guard(Sql sql, MetaService meta) {
        this.sql = sql;
        this.meta = meta;
    }

    public void studentReadable(long studentId) {
        CurrentUser.User user = CurrentUser.require();
        if ("ADMIN".equals(user.role())) {
            return;
        }
        Map<String, Object> row = sql.row("SELECT s.user_id, s.class_id FROM student s WHERE s.id = ?", studentId);
        if (row == null) {
            throw BizException.notFound("E-STU-001", "学生不存在");
        }
        if ("STUDENT".equals(user.role())) {
            if (Sql.asLong(row.get("userId"), -1) != user.id()) {
                throw BizException.forbidden(ErrorCodes.AUTH_FORBIDDEN, "学生仅能访问本人数据");
            }
            return;
        }
        long classId = Sql.asLong(row.get("classId"), 0);
        if (!classIds().contains(classId)) {
            throw BizException.forbidden(ErrorCodes.AUTH_FORBIDDEN, "教师仅能访问绑定班级的数据");
        }
    }

    public void classAccess(long classId) {
        CurrentUser.User user = CurrentUser.require();
        if ("ADMIN".equals(user.role())) {
            return;
        }
        if (!classIds().contains(classId)) {
            throw BizException.forbidden(ErrorCodes.AUTH_FORBIDDEN, "无权访问该班级");
        }
    }

    public List<Long> classIds() {
        CurrentUser.User user = CurrentUser.require();
        return meta.classIdsOf(user.id());
    }

    /** 当前登录学生的 studentId。 */
    public long currentStudentId() {
        CurrentUser.User user = CurrentUser.require();
        if (!"STUDENT".equals(user.role())) {
            throw BizException.forbidden(ErrorCodes.AUTH_FORBIDDEN, "仅学生账号可执行该操作");
        }
        Long studentId = sql.scalar("SELECT id FROM student WHERE user_id = ?", Long.class, user.id());
        if (studentId == null) {
            throw BizException.notFound("E-STU-001", "学生档案不存在");
        }
        return studentId;
    }

    /** 当前登录教师的 teacherId。 */
    public long currentTeacherId() {
        CurrentUser.User user = CurrentUser.require();
        if (!"TEACHER".equals(user.role())) {
            throw BizException.forbidden(ErrorCodes.AUTH_FORBIDDEN, "仅教师账号可执行该操作");
        }
        Long teacherId = sql.scalar("SELECT id FROM teacher WHERE user_id = ?", Long.class, user.id());
        if (teacherId == null) {
            throw BizException.notFound("E-TCH-001", "教师档案不存在");
        }
        return teacherId;
    }
}