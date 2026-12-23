package com.example.signupbackend.service.impl;

import com.example.signupbackend.entity.User;
import com.example.signupbackend.mapper.UserMapper;
import com.example.signupbackend.utils.JwtUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class WechatAuthService {
    private final WechatClient wechat;
    private final JdbcTemplate db;
    private final UserServiceImpl users;
    private final UserMapper mapper;
    private final JwtUtils jwt;
    private final TransactionTemplate tx;

    public Map<String, Object> login(String code) {
        String openId = wechat.openId(code);
        var ids = db.queryForList("SELECT user_id FROM user_wechat_binding WHERE appid=? AND openid=?",
                Long.class, wechat.appId, openId);
        if (!ids.isEmpty()) return session(mapper.findById(ids.get(0)));
        db.update("DELETE FROM wechat_login_ticket WHERE expires_at <= NOW() LIMIT 100");
        return Map.of("ticket", issue(openId, null));
    }

    private String issue(String openId, String phone) {
        String ticket = UUID.randomUUID().toString();
        db.update("""
                INSERT INTO wechat_login_ticket(digest,appid,openid,phone,expires_at)
                VALUES(UNHEX(SHA2(?,256)),?,?,?,DATE_ADD(NOW(), INTERVAL 15 MINUTE))
                """, ticket, wechat.appId, openId, phone);
        return ticket;
    }

    private record Identity(String openId, String phone) {}

    private Identity read(String ticket, boolean consume) {
        var rows = db.query("""
                SELECT openid,phone FROM wechat_login_ticket
                WHERE digest=UNHEX(SHA2(?,256)) AND appid=? AND expires_at>NOW()
                """ + (consume ? " FOR UPDATE" : ""),
                (rs, i) -> new Identity(rs.getString(1), rs.getString(2)), ticket, wechat.appId);
        if (rows.isEmpty()) throw new IllegalArgumentException("微信授权已过期，请重新登录");
        if (consume) db.update("DELETE FROM wechat_login_ticket WHERE digest=UNHEX(SHA2(?,256))", ticket);
        return rows.get(0);
    }

    public Map<String, Object> phone(String ticket, String code) {
        read(ticket, false);
        String phone = wechat.phone(code);
        return tx.execute(status -> {
            Identity id = read(ticket, true);
            boolean exists = mapper.findByUsernameOrPhone(phone) != null;
            return Map.of("ticket", issue(id.openId(), phone), "phone", phone, "exists", exists);
        });
    }

    public Map<String, Object> complete(Map<String, String> form, boolean register) {
        return tx.execute(status -> {
            Identity id = read(form.get("ticket"), true);
            User user;
            if (register) {
                if (id.phone() == null) throw new IllegalArgumentException("请先授权手机号");
                if (!org.springframework.util.StringUtils.hasText(form.get("area"))
                        || !org.springframework.util.StringUtils.hasText(form.get("address")))
                    throw new IllegalArgumentException("请填写单位地区和详细地址");
                var result = users.createUnitAccount(form, id.phone());
                if (result.get("error") != null) throw new IllegalArgumentException(switch (result.get("error").toString()) {
                    case "PHONE_EXISTS" -> "手机号已注册，请绑定已有账号";
                    case "UNIT_EXISTS" -> "单位已存在，请绑定已有账号或联系管理员";
                    case "PASSWORD_TOO_SHORT" -> "密码至少6位";
                    default -> "请检查负责人、单位及联系信息";
                });
                user = (User) result.get("user");
            } else {
                user = (User) users.login(form.get("username"), form.get("password")).get("user");
                if (user == null) throw new IllegalArgumentException("账号或密码错误，或账号已停用");
            }
            var auth = session(user);
            try {
                db.update("INSERT INTO user_wechat_binding(appid,openid,user_id) VALUES(?,?,?)",
                        wechat.appId, id.openId(), user.getId());
            } catch (DuplicateKeyException e) {
                throw new IllegalArgumentException("该微信或账号已有绑定，请使用账号密码登录后解绑");
            }
            return auth;
        });
    }

    public void unbind(User current, String password) {
        if (current == null) throw new SecurityException("请先登录");
        User user = (User) users.login(current.getUsername(), password).get("user");
        if (user == null || !current.getId().equals(user.getId())) throw new IllegalArgumentException("密码错误");
        requireAdmin(user);
        int removed = db.update("DELETE FROM user_wechat_binding WHERE appid=? AND user_id=?", wechat.appId, user.getId());
        if (removed == 0) throw new IllegalArgumentException("当前账号尚未绑定微信");
    }

    static void requireAdmin(User user) {
        if (user == null || !Integer.valueOf(1).equals(user.getEnabled()) || !"user".equals(user.getRole())
                || user.getUnitId() == null || (user.getUserType() != null && !"unit_admin".equals(user.getUserType()))) {
            throw new SecurityException("微信登录仅支持已启用的单位管理员账号");
        }
    }

    private Map<String, Object> session(User user) {
        requireAdmin(user);
        var data = new HashMap<>(users.getCurrentSession(user));
        User fresh = (User) data.get("user");
        requireAdmin(fresh);
        if (data.get("unit") == null) throw new SecurityException("单位不存在，请联系管理员");
        data.remove("error");
        data.put("token", jwt.generateToken(fresh.getUsername(), fresh.getRole()));
        return data;
    }
}
