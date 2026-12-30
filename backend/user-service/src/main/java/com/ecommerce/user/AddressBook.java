package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.auth.Permission;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import static com.ecommerce.user.CustomerErrors.check;

@RestController
@RequestMapping(value="/api/me/addresses",headers="X-Customer-Request=1")
class AddressBook {
    record Address(long id,String recipient,String phone,String region,String detail,String postcode,
                   boolean primary,boolean deliverable) {
        String formatted() { return recipient+" "+phone+" "+region+detail+" "+postcode; }
    }
    record Book(List<Address> items,List<String> regions) {}
    private final JdbcTemplate db;
    private final CustomerAccounts users;
    private final List<String> regions;

    AddressBook(JdbcTemplate db,CustomerAccounts users,
        @Value("${customer.delivery.regions:北京市,天津市,河北省,山西省,内蒙古自治区,辽宁省,吉林省,黑龙江省,上海市,江苏省,浙江省,安徽省,福建省,江西省,山东省,河南省,湖北省,湖南省,广东省,广西壮族自治区,海南省,重庆市,四川省,贵州省,云南省,西藏自治区,陕西省,甘肃省,青海省,宁夏回族自治区,新疆维吾尔自治区}") String allowed) {
        this.db=db;
        this.users=users;
        regions=Arrays.stream(allowed.split(",")).map(String::strip).filter(s->!s.isEmpty()).distinct().toList();
    }

    private List<Address> rows(long uid) {
        return db.query("select id,recipient,phone,region,detail,postcode,is_default from t_user_address "
            +"where user_id=? order by is_default desc,id",(r,n)->new Address(r.getLong(1),r.getString(2),
            r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getBoolean(7),regions.contains(r.getString(4))),uid);
    }
    @GetMapping
    ApiResponse<Book> list(HttpServletRequest request) {
        return ApiResponse.ok(new Book(rows(users.require(request,Permission.PROFILE_MANAGE_OWN)),regions));
    }

    // 同一顾客的地址变更都先锁定用户行，连同旧版默认地址一起提交。
    private long lock(HttpServletRequest request) {
        long uid=users.require(request,Permission.PROFILE_MANAGE_OWN);
        db.queryForObject("select id from t_user where id=? for update",Long.class,uid);
        return uid;
    }
    private ApiResponse<Book> sync(long uid,Long preferred) {
        var items=rows(uid);
        Address selected=items.stream().filter(a->a.deliverable() && (preferred==null || a.id()==preferred))
            .findFirst().orElse(null);
        check(preferred==null || selected!=null,"地址不存在或超出配送范围");
        db.update("update t_user_address set is_default=false where user_id=? and is_default=true",uid);
        if(selected!=null) db.update("update t_user_address set is_default=true where user_id=? and id=?",uid,selected.id());
        db.update("update t_user set default_address=? where id=?",selected==null?"":selected.formatted(),uid);
        return ApiResponse.ok(new Book(rows(uid),regions));
    }
    private String field(String s,int min,int max) {
        check(s!=null && s.strip().length()>=min && s.strip().length()<=max,"请检查收货人和详细地址");
        return s.strip();
    }
    private ApiResponse<Book> save(long uid,Long id,Address a) {
        check(a.region()!=null && regions.contains(a.region()),"该地区暂不配送");
        check(a.phone()!=null && a.phone().matches("1[3-9][0-9]{9}"),"手机号格式不正确");
        String postcode=Objects.toString(a.postcode(),"").strip();
        check(postcode.isEmpty() || postcode.matches("[0-9]{6}"),"邮编应为 6 位数字");
        String name=field(a.recipient(),1,40), detail=field(a.detail(),5,160);
        if(id==null) {
            db.update("insert into t_user_address(user_id,recipient,phone,region,detail,postcode) values(?,?,?,?,?,?)",
                uid,name,a.phone(),a.region(),detail,postcode);
            id=db.queryForObject("select max(id) from t_user_address where user_id=?",Long.class,uid);
        } else {
            check(db.update("update t_user_address set recipient=?,phone=?,region=?,detail=?,postcode=? where id=? and user_id=?",
                name,a.phone(),a.region(),detail,postcode,id,uid)==1,"未找到地址");
        }
        return sync(uid,a.primary()?id:null);
    }
    @PostMapping
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ApiResponse<Book> add(HttpServletRequest req,@RequestBody Address a) { return save(lock(req),null,a); }

    @PutMapping("/{id}")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ApiResponse<Book> edit(HttpServletRequest req,@PathVariable long id,@RequestBody Address a) {
        return save(lock(req),id,a);
    }
    @PutMapping("/{id}/default")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ApiResponse<Book> select(HttpServletRequest req,@PathVariable long id) { return sync(lock(req),id); }

    @DeleteMapping("/{id}")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ApiResponse<Book> remove(HttpServletRequest req,@PathVariable long id) {
        long uid=lock(req);
        check(db.update("delete from t_user_address where id=? and user_id=?",id,uid)==1,"未找到地址");
        return sync(uid,null);
    }
}
