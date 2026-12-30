package com.xiaofu.server.mapper;

import org.apache.ibatis.annotations.*;
import java.util.*;
import java.util.stream.Collectors;

/** Shared MyBatis CRUD. Table/column identifiers are always resolved by the repository allowlist. */
@Mapper
public interface RecordMapper {
    @SelectProvider(type=Sql.class,method="select") List<Map<String,Object>> select(@Param("table") String table,@Param("where") Map<String,Object> where,@Param("lock") boolean lock);
    @SelectProvider(type=Sql.class,method="selectShared") List<Map<String,Object>> selectShared(@Param("table") String table,@Param("id") String id,@Param("h2") boolean h2);
    @SelectProvider(type=Sql.class,method="selectIn") List<Map<String,Object>> selectIn(@Param("table") String table,@Param("column") String column,@Param("ids") List<String> ids);
    @SelectProvider(type=Sql.class,method="query") List<Map<String,Object>> query(@Param("table") String table,@Param("where") Map<String,Object> where,@Param("containsColumns") List<String> containsColumns,@Param("keyword") String keyword,@Param("orderBy") String orderBy,@Param("descending") boolean descending);
    @InsertProvider(type=Sql.class,method="insert") int insert(@Param("table") String table,@Param("row") Map<String,Object> row);
    @UpdateProvider(type=Sql.class,method="update") int update(@Param("table") String table,@Param("row") Map<String,Object> row);
    @DeleteProvider(type=Sql.class,method="delete") int delete(@Param("table") String table,@Param("id") String id);
    class Sql {
        private static String ident(Object s) { String name=String.valueOf(s); if(!name.matches("[a-z_]+"))throw new IllegalArgumentException("SQL identifier"); return "`"+name+"`"; }
        private static Map<String,Object> map(Map<String,Object> args,String key){return (Map<String,Object>)args.get(key);}
        public static String select(Map<String,Object> args){
            Map<String,Object> where=map(args,"where");
            String conditions=where.keySet().stream().map(k->ident(k)+" = #{where."+k+"}").collect(Collectors.joining(" AND "));
            return "SELECT * FROM "+ident(args.get("table"))+(conditions.isEmpty()?"":" WHERE "+conditions)+(Boolean.TRUE.equals(args.get("lock"))?" FOR UPDATE":"");
        }
        public static String selectShared(Map<String,Object> args){
            // H2 has no shared row lock; its conservative fallback is only used by integration tests.
            return "SELECT * FROM "+ident(args.get("table"))+" WHERE id=#{id}"+(Boolean.TRUE.equals(args.get("h2"))?" FOR UPDATE":" LOCK IN SHARE MODE");
        }
        public static String selectIn(Map<String,Object> args){
            List<?> ids=(List<?>)args.get("ids");
            if(ids.isEmpty())throw new IllegalArgumentException("Empty IN query");
            return "SELECT * FROM "+ident(args.get("table"))+" WHERE "+ident(args.get("column"))+" IN ("+java.util.stream.IntStream.range(0,ids.size()).mapToObj(i->"#{ids["+i+"]}").collect(Collectors.joining(","))+")";
        }
        public static String query(Map<String,Object> args){
            List<String> conditions=new ArrayList<>();
            map(args,"where").keySet().forEach(k->conditions.add(ident(k)+" = #{where."+k+"}"));
            List<String> columns=(List<String>)args.get("containsColumns");
            if(args.get("keyword")!=null&&!columns.isEmpty()){
                String joined=columns.stream().map(c->"COALESCE("+ident(c)+",'')").collect(Collectors.joining(","));
                conditions.add("LOWER("+(columns.size()==1?joined:"CONCAT("+joined+")")+") LIKE #{keyword} ESCAPE '!'");
            }
            Object order=args.get("orderBy");
            String ordering=order==null?" ORDER BY id ASC":" ORDER BY "+ident(order)+(Boolean.TRUE.equals(args.get("descending"))?" DESC":" ASC")+", id ASC";
            return "SELECT * FROM "+ident(args.get("table"))+(conditions.isEmpty()?"":" WHERE "+String.join(" AND ",conditions))+ordering;
        }
        public static String insert(Map<String,Object> args){
            Set<String> keys=map(args,"row").keySet();
            return "INSERT INTO "+ident(args.get("table"))+" ("+keys.stream().map(Sql::ident).collect(Collectors.joining(","))+") VALUES ("+keys.stream().map(k->"#{row."+k+"}").collect(Collectors.joining(","))+")";
        }
        public static String update(Map<String,Object> args){
            return "UPDATE "+ident(args.get("table"))+" SET "+map(args,"row").keySet().stream().filter(k->!k.equals("id")).map(k->ident(k)+" = #{row."+k+"}").collect(Collectors.joining(","))+" WHERE id=#{row.id}";
        }
        public static String delete(Map<String,Object> args){return "DELETE FROM "+ident(args.get("table"))+" WHERE id=#{id}";}
    }
}
