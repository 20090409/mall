package com.xiaofu.server.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xiaofu.pojo.Entities.*;
import org.springframework.stereotype.Component;
import java.lang.reflect.Field;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import javax.sql.DataSource;
import java.sql.SQLException;

@Component
public class Repository {
    private final RecordMapper mapper;
    private final ObjectMapper json;
    private final boolean h2;
    private static final Map<Class<?>,String> TABLES=Map.ofEntries(
        Map.entry(School.class,"school"),Map.entry(Product.class,"product"),Map.entry(Sku.class,"sku"),Map.entry(Bundle.class,"uniform_bundle"),
        Map.entry(User.class,"app_user"),Map.entry(CartItem.class,"cart_item"),Map.entry(Address.class,"user_address"),Map.entry(Order.class,"mall_order"),
        Map.entry(OrderItem.class,"order_item"),Map.entry(OrderCartItem.class,"order_cart_item"),Map.entry(Aftersale.class,"aftersale"),Map.entry(PaymentEvent.class,"payment_event"),Map.entry(RefundEvent.class,"refund_event"),Map.entry(Setting.class,"store_setting"),Map.entry(StockChange.class,"stock_change"));
    public Repository(RecordMapper mapper,ObjectMapper json,DataSource dataSource)throws SQLException{
        this.mapper=mapper;this.json=json;
        try(var connection=dataSource.getConnection()){this.h2="H2".equals(connection.getMetaData().getDatabaseProductName());}
    }
    private String table(Class<?> type){String name=TABLES.get(type);if(name==null)throw new IllegalArgumentException("Unknown entity");return name;}
    private String snake(String field){return field.replaceAll("([a-z])([A-Z])","$1_$2").toLowerCase(Locale.ROOT);}
    private Map<String,Object> fields(Object entity){
        Map<String,Object> out=new LinkedHashMap<>();
        for(Field f:entity.getClass().getDeclaredFields()){
            // 集合字段只用于 API 传输（如 Setting.homeBanners），不落库。
            if(Collection.class.isAssignableFrom(f.getType())||Map.class.isAssignableFrom(f.getType()))continue;
            try{f.setAccessible(true);out.put(snake(f.getName()),f.get(entity));}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
        }
        return out;
    }
    private <T>T entity(Class<T> type,Map<String,Object> row){
        try{
            T entity=type.getDeclaredConstructor().newInstance();
            for(Field f:type.getDeclaredFields()){
                f.setAccessible(true);Object v=row.get(snake(f.getName()));
                if(v==null) v=row.get(snake(f.getName()).toUpperCase(Locale.ROOT));
                if(v instanceof Timestamp ts&&f.getType()==LocalDateTime.class)v=ts.toLocalDateTime();
                if(v!=null)f.set(entity,json.convertValue(v,f.getType()));
            }
            return entity;
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    public <T>List<T> list(Class<T> type){return list(type,Map.of());}
    public <T>List<T> list(Class<T> type,Map<String,Object> criteria){
        validateColumns(type,criteria.keySet());
        return mapper.select(table(type),criteria,false).stream().map(row->entity(type,row)).toList();
    }
    private void validateColumns(Class<?> type,Collection<String> columns){
        Set<String> allowed=new HashSet<>();for(Field f:type.getDeclaredFields())allowed.add(snake(f.getName()));
        for(String column:columns)if(!allowed.contains(column))throw new IllegalArgumentException("Unknown column");
    }
    /** Bounded parameterized IN queries avoid an additional database round trip for every row. */
    public <T>List<T> listIn(Class<T> type,String column,Collection<String> ids){
        validateColumns(type,List.of(column));
        List<String> unique=ids.stream().filter(Objects::nonNull).distinct().toList();
        List<T> result=new ArrayList<>();
        for(int start=0;start<unique.size();start+=500){
            List<String> batch=unique.subList(start,Math.min(start+500,unique.size()));
            mapper.selectIn(table(type),column,batch).forEach(row->result.add(entity(type,row)));
        }
        return result;
    }
    /** Every identifier is allowlisted; user-provided search text is always a bound value. */
    public <T>List<T> query(Class<T> type,Map<String,Object> criteria,List<String> containsColumns,String keyword,String orderBy,boolean descending){
        validateColumns(type,criteria.keySet());validateColumns(type,containsColumns);if(orderBy!=null)validateColumns(type,List.of(orderBy));
        String like=keyword==null||keyword.isBlank()?null:"%"+keyword.trim().toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%";
        return mapper.query(table(type),criteria,containsColumns,like,orderBy,descending).stream().map(row->entity(type,row)).toList();
    }
    public <T>T get(Class<T> type,String id){return get(type,id,false);}
    public <T>T lock(Class<T> type,String id){return get(type,id,true);}
    /** Retained until transaction commit: concurrent buyers may read, administrators must wait. */
    public <T>T shareLock(Class<T> type,String id){if(id==null)return null;List<Map<String,Object>> rows=mapper.selectShared(table(type),id,h2);return rows.isEmpty()?null:entity(type,rows.get(0));}
    private <T>T get(Class<T> type,String id,boolean lock){if(id==null)return null;List<Map<String,Object>> rows=mapper.select(table(type),Map.of("id",id),lock);return rows.isEmpty()?null:entity(type,rows.get(0));}
    public void insert(Object entity){mapper.insert(table(entity.getClass()),fields(entity));}
    public void update(Object entity){mapper.update(table(entity.getClass()),fields(entity));}
    public void delete(Class<?> type,String id){mapper.delete(table(type),id);}
    public static String id(){return UUID.randomUUID().toString().replace("-","");}
}
