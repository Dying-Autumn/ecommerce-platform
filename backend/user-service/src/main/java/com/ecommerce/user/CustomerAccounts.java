package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.auth.*;
import jakarta.servlet.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.ecommerce.user.CustomerErrors.check;

@RestController
@RequestMapping(value="/api", headers="X-Customer-Request=1")
class CustomerAccounts {
    record Profile(long id,String username,String fullName,String email,String phone,String address) {}
    record SignUp(String username,String password,String email,String phone,String code) {}
    record Login(String username,String password,String captchaId,String captcha) {}
    record Contact(String email,String captchaId,String captcha) {}
    record Password(String oldPassword,String newPassword,String token) {}
    record Changes(String fullName,String email,String phone,String address,String code) {}
    private record Account(Profile profile,String hash) {}
    private record Identity(AuthPrincipal principal,String hash,long until) {}
    private static final long IDLE_MS=30*60_000L;
    private static final String KEY = "customer.identity";
    private final JdbcTemplate db;
    private final CustomerProofs proofs;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    private final CustomerSecurity security;
    CustomerAccounts(JdbcTemplate db,CustomerProofs proofs,CustomerSecurity security) {
        this.security=security;
        this.db=db;
        this.proofs=proofs;
    }
    private static String clean(String s) { return s==null?"":s.strip(); }
    private static String email(String s) {
        String value=clean(s).toLowerCase(Locale.ROOT);
        check(value.length()<=128 && value.matches("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}"),"邮箱格式不正确");
        return value;
    }
    private static String phone(String s) {
        String value=clean(s);
        check(value.matches("1[3-9][0-9]{9}"),"请输入正确的 11 位手机号");
        return value;
    }
    private static void validatePassword(String s) {
        check(s!=null && s.length()>=8 && s.getBytes(StandardCharsets.UTF_8).length<=72
            && s.matches("(?s).*[A-Za-z].*") && s.matches("(?s).*[0-9].*"),"密码需至少 8 位，含字母和数字，最多 72 字节");
    }
    private Optional<Account> find(String where,Object key) {
        return db.query("select id,username,full_name,email,phone,default_address,password_hash from t_user "
            +"where role=? and "+where,(r,n)->new Account(
                new Profile(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),
                    r.getString(5),r.getString(6)),r.getString(7)),UserRole.CUSTOMER.name(),key).stream().findFirst();
    }
    private Account current(HttpServletRequest req, Permission permission) {
        HttpSession session=req.getSession(false);
        if(session!=null && session.getAttribute(KEY) instanceof Identity id) {
            // 身份仅来自会话。客户端标识只用于拒绝其他标签页切换账户后的陈旧请求。
            String expected=req.getHeader("X-Customer-Id");
            AuthPrincipal principal = id.principal();
            if(expected!=null && !expected.equals(Long.toString(principal.userId())))
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"登录账户已切换，请重新进入");
            var a=find("id=?",principal.userId());
            if(id.until()>security.now() && a.isPresent() && id.hash().equals(a.get().hash())) {
                principal.requirePermission(permission);
                if(principal.role()!=UserRole.CUSTOMER || !principal.canAccessUserData(a.get().profile().id()))
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN,"无权访问该顾客数据");
                synchronized(org.springframework.web.util.WebUtils.getSessionMutex(session)) {
                    if(session.getAttribute(KEY) instanceof Identity live && live.principal().equals(principal)
                            && live.hash().equals(id.hash())) {
                        session.setAttribute(KEY,new Identity(principal,id.hash(),security.now()+IDLE_MS));
                        return a.get();
                    }
                    throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"会话已变更");
                }
            }
            if(session.getAttribute(KEY)==id) session.removeAttribute(KEY);
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"请先登录顾客账户");
    }
    long require(HttpServletRequest request,Permission permission) {
        return current(request,permission).profile().id();
    }

    @PostMapping("/auth/email-code")
    ApiResponse<Boolean> code(@RequestBody Contact input) {
        proofs.sendCode(email(input.email()));
        return ApiResponse.ok(true);
    }

    @PostMapping("/auth/register")
    ApiResponse<Boolean> register(@RequestBody SignUp input) {
        String name=clean(input.username()), address=email(input.email()), mobile=phone(input.phone());
        check(name.matches("[\\p{L}0-9_\\-]{2,64}"),"用户名为 2–64 个文字、数字、下划线或短横线");
        validatePassword(input.password());
        check(db.queryForObject("select count(*) from t_user where username=? or email=?",
            Integer.class,name,address)==0,"用户名或邮箱已被使用");
        proofs.verify(address,input.code());
        db.update("insert into t_user(username,email,phone,full_name,password_hash,role) values(?,?,?,?,?,?)",
            name,address,mobile,name,encoder.encode(input.password()),UserRole.CUSTOMER.name());
        return ApiResponse.ok(true);
    }

    @PostMapping("/auth/login")
    ApiResponse<Profile> login(@RequestBody Login input,HttpServletRequest req) {
        security.verify(req,input.captchaId(),input.captcha());
        String key=clean(input.username());
        var a=find(key.contains("@")?"email=?":"username=?",key);
        check(a.isPresent(),"用户名或密码不正确");
        security.authenticate(a.get().profile().id(),()->input.password()!=null && input.password().getBytes(StandardCharsets.UTF_8).length<=72
            && encoder.matches(input.password(),a.get().hash()));
        var session=req.getSession();
        req.changeSessionId();
        Profile profile = a.get().profile();
        AuthPrincipal principal = new AuthPrincipal(profile.id(),profile.username(),UserRole.CUSTOMER,null);
        session.setAttribute(KEY,new Identity(principal,a.get().hash(),security.now()+IDLE_MS));
        return ApiResponse.ok(profile);
    }
    // 检查剩余时间不刷新活跃时间，避免后台标签页无限续期。
    @GetMapping("/auth/remaining")
    ApiResponse<Long> remaining(HttpServletRequest req) {
        var session=req.getSession(false);
        if(session!=null && session.getAttribute(KEY) instanceof Identity id && id.until()>security.now()
            && Long.toString(id.principal().userId()).equals(req.getHeader("X-Customer-Id")))
            return ApiResponse.ok(id.until()-security.now());
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"登录已失效");
    }
    @PostMapping("/auth/logout")
    ApiResponse<Boolean> logout(HttpServletRequest req) {
        var session=req.getSession(false);
        if(session!=null) session.removeAttribute(KEY);
        return ApiResponse.ok(true);
    }

    @PostMapping("/auth/forgot-password")
    ApiResponse<Boolean> forgot(@RequestBody Contact contact,HttpServletRequest req) {
        security.verify(req,contact.captchaId(),contact.captcha());
        String address=email(contact.email());
        proofs.sendReset(address,find("email=?",address).filter(a->address.equalsIgnoreCase(a.profile().email()))
            .map(a->new CustomerProofs.Reset(a.profile().id(),a.hash(),address)));
        return ApiResponse.ok(true);
    }
    @PostMapping("/auth/reset-password")
    ApiResponse<Boolean> reset(@RequestBody Password form) {
        validatePassword(form.newPassword());
        var reset=proofs.consume(form.token());
        replacePassword(reset.id(),reset.hash(),reset.email(),form.newPassword());
        return ApiResponse.ok(true);
    }

    @GetMapping("/me")
    ApiResponse<Profile> me(HttpServletRequest request) {
        return ApiResponse.ok(current(request, Permission.PROFILE_MANAGE_OWN).profile());
    }
    @PatchMapping("/me")
    ApiResponse<Profile> update(HttpServletRequest request,@RequestBody Changes form) {
        var a=current(request, Permission.PROFILE_MANAGE_OWN);
        String name=clean(form.fullName()), address=clean(form.address());
        String target=email(form.email()), mobile=phone(form.phone());
        check(!name.isEmpty() && name.length()<=64 && address.length()<=255,"请检查姓名或地址长度");
        if(!target.equalsIgnoreCase(a.profile().email())) proofs.verify(target,form.code());
        check(db.update("update t_user set full_name=?,phone=?,email=?,default_address=case when exists (select 1 from t_user_address where user_id=?) then default_address else ? end where id=? and password_hash=? and email=?",
            name,mobile,target,a.profile().id(),address,a.profile().id(),a.hash(),a.profile().email())==1,"资料已变更，请刷新");
        return me(request);
    }
    @PutMapping("/me/password")
    ApiResponse<Boolean> password(HttpServletRequest request,@RequestBody Password form) {
        var a=current(request, Permission.PROFILE_MANAGE_OWN);
        validatePassword(form.newPassword());
        check(form.oldPassword()!=null && form.oldPassword().getBytes(StandardCharsets.UTF_8).length<=72
            && encoder.matches(form.oldPassword(),a.hash()),"原密码不正确");
        replacePassword(a.profile().id(),a.hash(),a.profile().email(),form.newPassword());
        return logout(request);
    }
    private void replacePassword(long id,String old,String email,String password) {
        check(db.update("update t_user set password_hash=? where id=? and password_hash=? and email=?",
            encoder.encode(password),id,old,email)==1,"凭证已失效，请重新验证");
    }
}
