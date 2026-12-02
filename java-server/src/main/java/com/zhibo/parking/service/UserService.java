package com.zhibo.parking.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.MapNormalize;
import com.zhibo.parking.common.PageData;
import com.zhibo.parking.entity.SysUser;
import com.zhibo.parking.mapper.SysUserMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.security.CurrentUser;
import com.zhibo.parking.security.PasswordUtil;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class UserService {

    private final SysUserMapper userMapper;
    private final AuthService authService;
    private final OpLogService opLogService;

    public UserService(SysUserMapper userMapper, AuthService authService, OpLogService opLogService) {
        this.userMapper = userMapper;
        this.authService = authService;
        this.opLogService = opLogService;
    }

    public PageData<Map<String, Object>> list(Integer page, Integer size) {
        int p = page == null || page < 1 ? 1 : page;
        int s = size == null || size < 1 ? 10 : size;
        long total = userMapper.selectCount(null);
        QueryWrapper<SysUser> query = new QueryWrapper<>();
        query.select("id", "username", "name", "role", "created_at");
        query.orderByAsc("id");
        query.last("LIMIT " + s + " OFFSET " + ((p - 1L) * s));
        return new PageData<>(MapNormalize.list(userMapper.selectMaps(query)), total);
    }

    public void create(String username, String password, String name, String role) {
        if (isBlank(username) || isBlank(password) || isBlank(name)) {
            throw new BizException("账号、密码、姓名必填");
        }
        if (userMapper.findByUsername(username) != null) {
            throw new BizException("账号已存在");
        }
        CurrentUser current = AuthContext.require();
        SysUser row = new SysUser();
        row.setUsername(username);
        row.setPassword(PasswordUtil.hash(password));
        row.setName(name);
        row.setRole("admin".equals(role) ? "admin" : "operator");
        try {
            userMapper.insert(row);
        } catch (DuplicateKeyException error) {
            throw new BizException("账号已存在");
        }
        opLogService.log(current.username(), "新增用户", username);
    }

    public void delete(Long id) {
        CurrentUser current = AuthContext.require();
        if (id != null && id == current.id()) {
            throw new BizException("不能删除自己");
        }
        userMapper.deleteById(id);
        opLogService.log(current.username(), "删除用户", "ID:" + id);
    }

    public void resetPassword(Long id, String newPassword) {
        if (isBlank(newPassword) || newPassword.length() < 6) {
            throw new BizException("新密码至少6位");
        }
        SysUser existing = userMapper.selectById(id);
        if (existing == null) {
            throw new BizException("用户不存在");
        }
        CurrentUser current = AuthContext.require();
        SysUser patch = new SysUser();
        patch.setId(id);
        patch.setPassword(PasswordUtil.hash(newPassword));
        userMapper.updateById(patch);
        authService.revokeAllForUser(id);
        opLogService.log(current.username(), "重置密码", "用户ID:" + id);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isEmpty();
    }
}
