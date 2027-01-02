package com.ecommerce.user;

import com.ecommerce.common.ApiResponse;
import com.ecommerce.common.status.ProductShelfStatus;
import com.ecommerce.common.status.OrderStatus;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.*;
import static com.ecommerce.user.CustomerErrors.check;

@RestController
@RequestMapping("/api/goods")
class GoodsCatalog {
    record Goods(String sku, String name, String category, BigDecimal price, int stock,
                 ProductShelfStatus shelfStatus, String listedAt, long sales,
                 String image, String description, String specification) {
        public boolean isOnShelf() { return shelfStatus == ProductShelfStatus.ON_SHELF; }
        public boolean isAvailable() { return stock > 0 && isOnShelf(); }
    }
    record Page(List<Goods> items, List<String> categories, boolean hasMore, boolean hasShelf, boolean hasListedAt, long total) {}
    record Columns(boolean shelf, boolean listed, boolean image, boolean description, boolean spec) {}

    private final JdbcTemplate db;
    GoodsCatalog(JdbcTemplate db) { this.db = db; }

    // 兼容未执行 V3 的最小表结构（如隔离单测），有展示字段时自动投影返回。
    private Columns columns() {
        return db.query("select * from t_inventory_sku where 1=0", rs -> {
            var meta = rs.getMetaData();
            var cols = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            for (int i = 1; i <= meta.getColumnCount(); i++) cols.add(meta.getColumnName(i));
            return new Columns(
                cols.contains("shelf_status"),
                cols.contains("listed_at"),
                cols.contains("image_url"),
                cols.contains("description"),
                cols.contains("specification")
            );
        });
    }

    private String projection(Columns c, boolean sales) {
        return "select g.sku,g.product_name,g.category,g.unit_price,g.available_stock,"
            + (c.shelf ? "g.shelf_status" : ":onShelf") + " as shelf,"
            + (c.listed ? "g.listed_at" : "null") + " as listed,"
            + (sales ? """
                coalesce((select sum(i.quantity) from t_order_item i join t_order o on o.order_no=i.order_no
                          where i.sku=g.sku and o.status in
                          (:paidStatuses)),0)
                """ : "0") + " as sold,"
            + (c.image ? "g.image_url" : "null") + " as image,"
            + (c.description ? "g.description" : "null") + " as descr,"
            + (c.spec ? "g.specification" : "null") + " as spec from t_inventory_sku g where 1=1 "
            + (c.shelf ? "and g.shelf_status <> :draft " : "");
    }

    private List<Goods> query(String sql, Map<String, Object> args) {
        var params = new HashMap<>(args);
        params.put("draft", ProductShelfStatus.DRAFT.name());
        params.put("onShelf", ProductShelfStatus.ON_SHELF.name());
        params.put("paidStatuses", EnumSet.of(OrderStatus.PAID,OrderStatus.STORE_ACCEPTED,
            OrderStatus.SENT_TO_SUPPLIER,OrderStatus.SUPPLIER_ACCEPTED,OrderStatus.DELIVERED,
            OrderStatus.COMPLETED).stream().map(Enum::name).toList());
        return new NamedParameterJdbcTemplate(db).query(sql, params, (rs,n) -> new Goods(
            rs.getString(1),rs.getString(2),rs.getString(3),rs.getBigDecimal(4),
            rs.getInt(5),ProductShelfStatus.valueOf(rs.getString(6)),rs.getString(7),rs.getLong(8),
            rs.getString(9),rs.getString(10),rs.getString(11)));
    }

    Map<String,Goods> bySku(Collection<String> keys) {
        if (keys.isEmpty()) return Map.of();
        Map<String,Goods> result = new HashMap<>();
        for (Goods g : query(projection(columns(),false)+" and g.sku in (:keys)", Map.of("keys",keys))) {
            result.put(g.sku,g);
        }
        return result;
    }

    record Feedback(int rating,String content,java.time.LocalDateTime createdAt) {}
    record Detail(Goods product,String image,String specification,String description,String supplier,
                  List<Feedback> reviews,boolean hasMore) {}

    @GetMapping("/{sku}")
    ApiResponse<Detail> detail(@PathVariable String sku,@RequestParam(defaultValue="0") int page) {
        check(page>=0 && page<=100000,"评价页码无效");
        var product=query(projection(columns(),true)+" and g.sku=:sku",Map.of("sku",sku)).stream().findFirst()
            .orElseThrow(()->new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND,"商品不存在或暂未发布"));
        // 仅读取团队商品表中已有的展示字段，不向客户端暴露整行库存记录。
        var data=db.queryForMap("select * from t_inventory_sku where sku=?",sku);
        String supplier=Objects.toString(data.get("supplier_name"),null);
        if(supplier==null && data.get("supplier_id")!=null) supplier="供应商编号 "+data.get("supplier_id");
        var reviews=db.query("select rating,content,created_at from t_product_review where sku=? order by id desc limit 11 offset ?",
            (r,n)->new Feedback(r.getInt(1),r.getString(2),r.getTimestamp(3).toLocalDateTime()),sku,page*10);
        return ApiResponse.ok(new Detail(product,Objects.toString(data.get("image_url"),null),
            Objects.toString(data.getOrDefault("specification",data.get("specs")),null),
            Objects.toString(data.get("description"),null),supplier,
            reviews.subList(0,Math.min(10,reviews.size())),reviews.size()>10));
    }

    @GetMapping
    ApiResponse<Page> search(@RequestParam(defaultValue="") String keyword,
            @RequestParam(defaultValue="") String category, @RequestParam(required=false) BigDecimal minPrice,
            @RequestParam(required=false) BigDecimal maxPrice, @RequestParam(defaultValue="default") String sort,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        check(page>=0 && page<=100000 && size>=1 && size<=100, "分页参数不正确");
        check(keyword.length()<=128 && category.length()<=64, "搜索条件过长");
        for (BigDecimal p : Arrays.asList(minPrice,maxPrice))
            check(p==null || (p.signum()>=0 && p.scale()<=2 && p.compareTo(new BigDecimal("9999999999.99"))<=0), "价格范围不正确");
        check(minPrice==null || maxPrice==null || minPrice.compareTo(maxPrice)<=0, "最低价不能高于最高价");
        Columns c = columns();
        String order = switch(sort) {
            case "default" -> "g.sku";
            case "new" -> { check(c.listed,"暂未接入上架时间"); yield "listed desc,g.sku"; }
            case "priceAsc" -> "g.unit_price,g.sku";
            case "priceDesc" -> "g.unit_price desc,g.sku";
            case "sales" -> "sold desc,g.sku";
            default -> throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.BAD_REQUEST,"排序方式不正确");
        };
        var args = new HashMap<String,Object>();
        String where = " where 1=1 " + (c.shelf ? "and g.shelf_status <> :draft " : "");
        if (!keyword.isBlank()) {
            where += c.description
                ? " and (locate(:kw,g.product_name)>0 or locate(:kw,g.sku)>0 or locate(:kw,coalesce(g.description,''))>0)"
                : " and (locate(:kw,g.product_name)>0 or locate(:kw,g.sku)>0)";
            args.put("kw",keyword.trim());
        }
        if (!category.isBlank()) { where+=" and g.category=:category"; args.put("category",category); }
        if (minPrice!=null) { where+=" and g.unit_price>=:lo"; args.put("lo",minPrice); }
        if (maxPrice!=null) { where+=" and g.unit_price<=:hi"; args.put("hi",maxPrice); }
        var countParams = new HashMap<>(args);
        countParams.put("draft", ProductShelfStatus.DRAFT.name());
        Long totalObj = new NamedParameterJdbcTemplate(db)
            .queryForObject("select count(*) from t_inventory_sku g" + where, countParams, Long.class);
        long total = totalObj == null ? 0L : totalObj;
        String sql = projection(c,true) + where.replaceFirst("^ where 1=1 ", " ");
        args.put("limit",size+1);
        args.put("offset",page*size);
        var rows=query(sql+" order by "+order+" limit :limit offset :offset",args);
        var categories=c.shelf
            ? db.queryForList("select distinct category from t_inventory_sku where shelf_status <> ? order by category",
                String.class,ProductShelfStatus.DRAFT.name())
            : db.queryForList("select distinct category from t_inventory_sku order by category",String.class);
        return ApiResponse.ok(new Page(rows.subList(0,Math.min(rows.size(),size)),categories,rows.size()>size,c.shelf,c.listed,total));
    }
}
