package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.status.OrderStatus;
import com.ecommerce.common.auth.Permission;
import org.springframework.transaction.annotation.Isolation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static com.ecommerce.user.CustomerErrors.check;

@RestController
@RequestMapping(value="/api/cart",headers="X-Customer-Request=1")
class CartController {
    record Entry(String sku,BigDecimal quantity) {}
    record Update(String sku,BigDecimal quantity,Long version) {}
    record Batch(UUID mergeId,List<Entry> items) {}
    record Row(Long id,String sku,String name,BigDecimal price,int quantity,int stock,String issue,BigDecimal subtotal) {}
    record Cart(long version,List<Row> items,BigDecimal total,List<String> messages) {}
    private final CustomerAccounts users;
    private final GoodsCatalog goods;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    CartController(CustomerAccounts users,GoodsCatalog goods,JdbcTemplate db,ObjectMapper json) {
        this.users=users;
        this.goods=goods;
        this.db=db;
        this.json=json;
    }

    private long uid(HttpServletRequest req) { return users.require(req,Permission.CART_MANAGE); }

    private void lock(long uid,Long expected) {
        db.update("insert into t_cart(user_id) values(?) on duplicate key update user_id=user_id",uid);
        long version=db.queryForObject("select version from t_cart where user_id=? for update",Long.class,uid);
        if(expected!=null && expected!=version)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"购物车已更新，请刷新后再操作");
    }
    private void bump(long uid) {
        db.update("update t_cart set version=version+1 where user_id=?",uid);
    }

    private Map<String,Integer> group(List<Entry> entries) {
        check(entries!=null && entries.size()<=200,"游客购物车最多 200 行");
        Map<String,Integer> counts=new TreeMap<>();
        for (var e:entries) {
            check(e!=null && e.sku()!=null && !e.sku().isBlank() && e.sku().length()<=32,"商品标识无效");
            BigDecimal qty=e.quantity();
            check(qty!=null && qty.signum()>0 && qty.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE))<=0
                && qty.stripTrailingZeros().scale()<=0,"商品数量必须是正整数");
            check(counts.put(e.sku(),qty.intValueExact())==null,"同一规格不能重复提交");
        }
        return counts;
    }

    private ApiResponse<Cart> accountCart(long uid,List<String> messages) {
        return view(uid,null,messages,null);
    }

    private ApiResponse<Cart> view(Long uid,Map<String,Integer> guest,List<String> messages,String changedSku) {
        long version=0;
        Map<String,Integer> lines=new LinkedHashMap<>();
        Map<String,Long> ids=new HashMap<>();
        if(uid==null) lines.putAll(guest);
        else {
            version=db.queryForObject("select coalesce(max(version),0) from t_cart where user_id=?",Long.class,uid);
            db.query("select id,sku,quantity from t_cart_item where user_id=? order by id",rs->{
                ids.put(rs.getString(2),rs.getLong(1));
                lines.put(rs.getString(2),rs.getInt(3));
            },uid);
        }
        var catalog=goods.bySku(lines.keySet());
        var rows=new ArrayList<Row>();
        BigDecimal total=BigDecimal.ZERO;
        for(var line:lines.entrySet()) {
            String sku=line.getKey();
            int qty=line.getValue();
            var g=catalog.get(sku);
            // 游客写入前使用本次查询到的库存。单纯刷新时不篡改已有的失效行。
            if(sku.equals(changedSku)) {
                check(g!=null && g.isAvailable(),"已下架或售罄，请刷新商品");
                if(qty>g.stock()) {
                    qty=g.stock();
                    messages.add(sku+" 已调整至库存上限 "+qty);
                }
            }
            String issue=g==null || !g.isOnShelf() ? "已下架"
                : g.stock()==0?"已售罄":qty>g.stock()?"库存不足，请调整数量":"";
            var price=g==null?BigDecimal.ZERO:g.price();
            var sum=issue.isEmpty()?price.multiply(BigDecimal.valueOf(qty)):BigDecimal.ZERO;
            rows.add(new Row(ids.get(sku),sku,g==null?sku:g.name(),price,qty,g==null?0:g.stock(),issue,sum));
            total=total.add(sum);
        }
        return ApiResponse.ok(new Cart(version,rows,total,messages));
    }

    @PostMapping("/preview")
    ApiResponse<Cart> preview(@RequestBody List<Entry> entries,@RequestParam(required=false) String changedSku) {
        return view(null,group(entries),new ArrayList<>(),changedSku);
    }

    @GetMapping
    @Transactional(readOnly=true)
    ApiResponse<Cart> read(HttpServletRequest req) { return accountCart(uid(req),List.of()); }

    @PostMapping("/items")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    ApiResponse<Cart> save(HttpServletRequest req,@RequestBody Update update) {
        long uid=uid(req);
        check(update.version()!=null,"缺少购物车版本");
        var items=group(List.of(new Entry(update.sku(),update.quantity())));
        lock(uid,update.version());
        var catalog=goods.bySku(items.keySet());
        check(catalog.containsKey(update.sku()) && catalog.get(update.sku()).isAvailable(),"已下架或售罄");
        var messages=apply(uid,items,catalog,false);
        bump(uid);
        return accountCart(uid,messages);
    }

    @DeleteMapping({"/items","/items/{sku}"})
    @Transactional
    ApiResponse<Cart> delete(HttpServletRequest req,@PathVariable(required=false) String sku,@RequestParam long version) {
        long uid=uid(req);
        lock(uid,version);
        if(sku==null) db.update("delete from t_cart_item where user_id=?",uid);
        else db.update("delete from t_cart_item where user_id=? and sku=?",uid,sku);
        bump(uid);
        return accountCart(uid,List.of());
    }

    private List<String> apply(long uid,Map<String,Integer> changes,Map<String,GoodsCatalog.Goods> catalog,boolean merge) {
        List<String> messages=new ArrayList<>();
        changes.forEach((sku,count)->{
            var g=catalog.get(sku);
            if(g==null || !g.isAvailable()) {
                messages.add(sku+" 已下架或售罄，未加入");
                return;
            }
            long desired=count;
            if(merge) {
                var previous=db.queryForList("select quantity from t_cart_item where user_id=? and sku=? for update",Integer.class,uid,sku);
                if(!previous.isEmpty()) desired+=previous.get(0);
            }
            int qty=(int)Math.min(desired,g.stock());
            if(qty<desired) messages.add(sku+" 已调整至库存上限 "+qty);
            db.update("insert into t_cart_item(user_id,sku,quantity) values(?,?,?) on duplicate key update quantity=?",
                uid,sku,qty,qty);
        });
        return messages;
    }

    record Repurchase(UUID mergeId) {}
    @PostMapping("/repurchase/{orderNo}")
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    ApiResponse<Cart> repurchase(HttpServletRequest req,@PathVariable String orderNo,@RequestBody Repurchase batch)
            throws JsonProcessingException,NoSuchAlgorithmException {
        long uid=users.require(req,Permission.ORDER_READ_OWN);
        var items=db.query("select i.sku,sum(i.quantity) from t_order_item i join t_order o on i.order_no=o.order_no "
            +"where o.user_id=? and o.order_no=? and o.status=? group by i.sku",
            (r,n)->new Entry(r.getString(1),r.getBigDecimal(2)),uid,orderNo,OrderStatus.COMPLETED.name());
        check(!items.isEmpty(),"只能再次购买本人已完成订单中的商品");
        return merge(req,new Batch(batch.mergeId(),items));
    }

    @PostMapping("/merge")
    @Transactional(rollbackFor=Exception.class,isolation=Isolation.READ_COMMITTED)
    ApiResponse<Cart> merge(HttpServletRequest req,@RequestBody Batch batch) throws JsonProcessingException,NoSuchAlgorithmException {
        long uid=uid(req);
        var changes=group(batch.items());
        check(batch.mergeId()!=null && !changes.isEmpty(),"缺少合并批次或条目");
        String id=batch.mergeId().toString();
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(changes)));
        lock(uid,null);
        var receipts=db.queryForList("select payload_hash,result_json from t_cart_merge where user_id=? and merge_id=? for update",uid,id);
        if(!receipts.isEmpty()) {
            var receipt=receipts.get(0);
            if(!hash.equals(receipt.get("payload_hash")))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"同一批次的购物车内容不一致");
            return accountCart(uid,Arrays.asList(json.readValue((String)receipt.get("result_json"),String[].class)));
        }
        var messages=apply(uid,changes,goods.bySku(changes.keySet()),true);
        bump(uid);
        db.update("insert into t_cart_merge(user_id,merge_id,payload_hash,result_json) values(?,?,?,?)",
            uid,id,hash,json.writeValueAsString(messages));
        return accountCart(uid,messages);
    }
}
