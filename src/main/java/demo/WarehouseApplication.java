package demo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication @RestController @RequestMapping("/api")
public class WarehouseApplication {
 private static final Map<String,List<String>> FIELDS=Map.of(
  "departments",List.of("name","manager","phone","description"),
  "suppliers",List.of("name","contact","phone","address"),
  "products",List.of("name","sku","department_id","unit","stock","min_stock","unit_price"),
  "purchases",List.of("product_id","supplier_id","quantity","unit_price","purchased_on","note"),
  "returns",List.of("product_id","supplier_id","quantity","unit_price","returned_on","reason"),
  "sales",List.of("product_id","quantity","unit_price","sold_on","customer","note")
 );
 private final JdbcTemplate db;
 public WarehouseApplication(JdbcTemplate db){this.db=db;}
 public static void main(String[] args){SpringApplication.run(WarehouseApplication.class,args);}
 @GetMapping("/{module}") List<Map<String,Object>> list(@PathVariable String module){fields(module);return db.queryForList("SELECT * FROM "+module+" ORDER BY id DESC");}
 @GetMapping("/stats") Map<String,Object> stats(){
  Map<String,Object> summary=db.queryForMap("SELECT COALESCE(SUM(stock*unit_price),0) inventory_value, COALESCE(SUM(CASE WHEN stock<=min_stock THEN 1 ELSE 0 END),0) low_stock, (SELECT COALESCE(SUM(quantity*unit_price),0) FROM sales) sales_amount, (SELECT COALESCE(SUM(quantity),0) FROM purchases) purchase_units, (SELECT COALESCE(SUM(quantity),0) FROM returns) return_units, (SELECT COALESCE(SUM(quantity),0) FROM sales) sales_units FROM products");
  summary.put("topProducts",db.queryForList("SELECT name,stock,min_stock FROM products ORDER BY stock DESC LIMIT 8"));return summary;
 }
 @PostMapping("/{module}") @ResponseStatus(HttpStatus.CREATED) @Transactional
 void create(@PathVariable String module,@RequestBody Map<String,Object> input){
  List<String> cols=fields(module);List<Object> args=new ArrayList<>();for(String col:cols)args.add(validate(col,input.get(col)));
  if(module.equals("returns")||module.equals("sales"))adjustStock(input.get("product_id"),-quantity(input.get("quantity")));
  db.update("INSERT INTO "+module+" ("+String.join(",",cols)+") VALUES ("+String.join(",",Collections.nCopies(cols.size(),"?"))+")",args.toArray());
  if(module.equals("purchases"))adjustStock(input.get("product_id"),quantity(input.get("quantity")));
 }
 @PutMapping("/{module}/{id}") @Transactional void edit(@PathVariable String module,@PathVariable long id,@RequestBody Map<String,Object> input){
  if(!List.of("departments","suppliers","products").contains(module))throw error(HttpStatus.METHOD_NOT_ALLOWED,"库存流水为历史记录，不支持修改");
  List<String> cols=fields(module);List<Object> args=new ArrayList<>();for(String col:cols)args.add(validate(col,input.get(col)));args.add(id);
  String set=String.join(",",cols.stream().map(c->c+"=?").toList());if(db.update("UPDATE "+module+" SET "+set+" WHERE id=?",args.toArray())==0)throw error(HttpStatus.NOT_FOUND,"记录不存在");
 }
 @DeleteMapping("/{module}/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) void delete(@PathVariable String module,@PathVariable long id){
  if(!List.of("departments","suppliers","products").contains(module))throw error(HttpStatus.METHOD_NOT_ALLOWED,"库存流水为历史记录，不支持删除");
  if(db.update("DELETE FROM "+module+" WHERE id=?",id)==0)throw error(HttpStatus.NOT_FOUND,"记录不存在");
 }
 private void adjustStock(Object productId,int delta){int changed=db.update("UPDATE products SET stock=stock+? WHERE id=? AND stock+?>=0",delta,productId,delta);if(changed==0){if(db.queryForList("SELECT id FROM products WHERE id=?",productId).isEmpty())throw error(HttpStatus.BAD_REQUEST,"商品不存在");throw error(HttpStatus.CONFLICT,"库存不足，无法完成出库");}}
 private int quantity(Object v){return Integer.parseInt(String.valueOf(v));}
 private List<String> fields(String module){List<String> cols=FIELDS.get(module);if(cols==null)throw error(HttpStatus.NOT_FOUND,"模块不存在");return cols;}
 private Object validate(String col,Object v){
  if(col.endsWith("_on")){try{return LocalDate.parse(String.valueOf(v));}catch(DateTimeParseException e){throw error(HttpStatus.BAD_REQUEST,"日期格式无效");}}
  if(col.endsWith("_id")){try{long id=Long.parseLong(String.valueOf(v));if(id>0)return id;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"请选择有效关联资料");}
  if(col.equals("quantity")||col.equals("stock")||col.equals("min_stock")){try{int n=Integer.parseInt(String.valueOf(v));if(n>=0&&(!col.equals("quantity")||n>0))return n;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"数量必须为有效的非负整数，业务数量需大于零");}
  if(col.equals("unit_price")){try{BigDecimal n=new BigDecimal(String.valueOf(v));if(n.signum()>=0&&n.scale()<=2)return n;}catch(NumberFormatException ignored){}throw error(HttpStatus.BAD_REQUEST,"单价必须为非负金额且最多两位小数");}
  int max=switch(col){case "description","note","reason"->800;case "address"->200;case "name"->150;default->100;};if(v instanceof String s&&!s.isBlank()&&s.strip().length()<=max)return s.strip();throw error(HttpStatus.BAD_REQUEST,"字段 "+col+" 不能为空或长度超限");
 }
 private ResponseStatusException error(HttpStatus s,String m){return new ResponseStatusException(s,m);}
 @ExceptionHandler(ResponseStatusException.class) ResponseEntity<Map<String,String>> problem(ResponseStatusException e){return ResponseEntity.status(e.getStatus()).body(Map.of("error",e.getReason()));}
 @ExceptionHandler(DataIntegrityViolationException.class) @ResponseStatus(HttpStatus.CONFLICT) Map<String,String> conflict(){return Map.of("error","编号重复、关联记录不存在或仍被业务记录引用");}
}
