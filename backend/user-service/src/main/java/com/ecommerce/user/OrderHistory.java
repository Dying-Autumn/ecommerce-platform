package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.auth.Permission;
import com.ecommerce.common.status.OrderStatus;
import com.ecommerce.common.status.PaymentStatus;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.*;
import static com.ecommerce.user.CustomerErrors.check;
import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(value="/api/me/orders",headers="X-Customer-Request=1")
class OrderHistory {
    record Summary(String orderNo,LocalDateTime createdAt,BigDecimal total,String status,String label) {
        public boolean isConfirmable() { return OrderStatus.DELIVERED.name().equals(status); }
        public boolean isCompleted() { return OrderStatus.COMPLETED.name().equals(status); }
    }
    record Option(OrderStatus value,String label) {}
    record Review(long itemId,BigDecimal rating,String content) {}
    record Item(long id,boolean reviewed,String name,String sku,int quantity,BigDecimal price,BigDecimal subtotal) {}
    record Event(LocalDateTime at,String label) {}
    record Detail(String address,String tracking,String reason,List<Item> items,List<Event> events,
                  boolean partial,String card,BigDecimal paid) {}

    private final CustomerAccounts users;
    private final JdbcTemplate db;
    private final ObjectProvider<OrderTimeline> timeline;
    private final ObjectProvider<OrderReceipt> receipt;
    OrderHistory(CustomerAccounts users,JdbcTemplate db,ObjectProvider<OrderTimeline> timeline,ObjectProvider<OrderReceipt> receipt) {
        this.receipt=receipt;
        this.users=users;
        this.db=db;
        this.timeline=timeline;
    }
    private String label(String status) {
        try { return OrderStatus.valueOf(status).label(); }
        catch(IllegalArgumentException e) { return "状态待更新"; }
    }

    @GetMapping("/statuses")
    ApiResponse<List<Option>> statuses(HttpServletRequest req) {
        users.require(req,Permission.ORDER_READ_OWN);
        return ApiResponse.ok(Arrays.stream(OrderStatus.values()).map(x->new Option(x,x.label())).toList());
    }

    @GetMapping
    ApiResponse<List<Summary>> list(HttpServletRequest req,@RequestParam(required=false) OrderStatus status,
            @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to) {
        long uid=users.require(req,Permission.ORDER_READ_OWN);
        check(from==null || to==null || !from.isAfter(to),"开始日期不能晚于结束日期");
        String sql="select order_no,created_at,total_amount,status from t_order where user_id=?";
        var args=new ArrayList<Object>();
        args.add(uid);
        if(status!=null) { sql+=" and status=?"; args.add(status.name()); }
        if(from!=null) { sql+=" and created_at>=?"; args.add(from.atStartOfDay()); }
        if(to!=null) { sql+=" and created_at<?"; args.add(to.plusDays(1).atStartOfDay()); }
        return ApiResponse.ok(db.query(sql+" order by created_at desc,order_no desc",(r,n)->new Summary(
            r.getString(1),r.getTimestamp(2).toLocalDateTime(),r.getBigDecimal(3),r.getString(4),label(r.getString(4))),args.toArray()));
    }

    @PostMapping("/{orderNo}/confirm")
    ApiResponse<Boolean> confirm(HttpServletRequest req,@PathVariable String orderNo) {
        long uid=users.require(req,Permission.ORDER_CONFIRM_OWN);
        var states=db.queryForList("select status from t_order where user_id=? and order_no=?",String.class,uid,orderNo);
        if(states.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"未找到订单");
        check(OrderStatus.DELIVERED.name().equals(states.get(0)) &&
            OrderStatus.DELIVERED.canTransitionTo(OrderStatus.COMPLETED),"只能确认已发货的订单");
        var service=receipt.getIfAvailable();
        if(service==null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"订单模块尚未接入确认收货，订单状态未变更");
        if(!service.confirm(uid,orderNo)) throw new ResponseStatusException(HttpStatus.CONFLICT,"订单已变更，请刷新");
        return ApiResponse.ok(true);
    }

    @PostMapping("/{orderNo}/reviews")
    ApiResponse<Boolean> review(HttpServletRequest req,@PathVariable String orderNo,@RequestBody Review review) {
        long uid=users.require(req,Permission.REVIEW_CREATE);
        var stars=review.rating();
        String content=Objects.toString(review.content(),"").strip();
        check(stars!=null && stars.compareTo(BigDecimal.ONE)>=0 && stars.compareTo(BigDecimal.valueOf(5))<=0
            && stars.stripTrailingZeros().scale()<=0,"评分应为 1 至 5 星");
        check(!content.isBlank() && content.length()<=1000,"评价需填写 1 至 1000 个字");
        try {
            int count=db.update("insert into t_product_review(user_id,order_item_id,sku,rating,content) "
                +"select o.user_id,i.id,i.sku,?,? from t_order o join t_order_item i on i.order_no=o.order_no "
                +"where o.user_id=? and o.order_no=? and o.status=? and i.id=?",
                stars.intValueExact(),content,uid,orderNo,OrderStatus.COMPLETED.name(),review.itemId());
            check(count==1,"只能评价本人已完成订单中的商品");
        } catch(org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"该商品已评价");
        }
        return ApiResponse.ok(true);
    }

    @GetMapping("/{orderNo}")
    ApiResponse<Detail> detail(HttpServletRequest req,@PathVariable String orderNo) {
        long uid=users.require(req,Permission.ORDER_READ_OWN);
        var head=db.queryForList("select shipping_address,tracking_no,reject_reason,status,created_at,updated_at "
            +"from t_order where user_id=? and order_no=?",uid,orderNo);
        if(head.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"未找到订单");
        var row=head.get(0);
        var items=db.query("select i.product_name,i.sku,i.quantity,i.unit_price,i.subtotal,i.id,r.id is not null "
            +"from t_order_item i left join t_product_review r on r.order_item_id=i.id where i.order_no=? order by i.id",
            (r,n)->new Item(r.getLong(6),r.getBoolean(7),r.getString(1),r.getString(2),r.getInt(3),r.getBigDecimal(4),r.getBigDecimal(5)),orderNo);
        var events=new ArrayList<Event>();
        var source=timeline.getIfAvailable();
        if(source!=null) for(var e:source.events(uid,orderNo)) events.add(new Event(e.at(),e.status().label()));
        boolean partial=events.isEmpty();
        if(partial) {
            events.add(new Event(time(row.get("created_at")),"订单创建"));
            events.add(new Event(time(row.get("updated_at")),"最近更新 · "+label((String)row.get("status"))));
        }
        events.sort(Comparator.comparing(Event::at));
        var payments=db.queryForList("select card_masked,amount from t_payment_record where order_no=? "
            +"and payment_status in (?,?) order by created_at desc limit 1",orderNo,
            PaymentStatus.SUCCESS.name(),PaymentStatus.REFUNDED.name());
        String card=null;
        BigDecimal paid=null;
        if(!payments.isEmpty()) {
            String digits=payments.get(0).get("card_masked").toString().replaceAll("[^0-9]","");
            if(digits.length()>=4) card="**** "+digits.substring(digits.length()-4);
            paid=(BigDecimal)payments.get(0).get("amount");
        }
        return ApiResponse.ok(new Detail((String)row.get("shipping_address"),(String)row.get("tracking_no"),
            (String)row.get("reject_reason"),items,events,partial,card,paid));
    }

    private LocalDateTime time(Object value) {
        return value instanceof LocalDateTime t?t:((java.sql.Timestamp)value).toLocalDateTime();
    }
}
